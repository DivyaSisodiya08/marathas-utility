package com.marathas.utility.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.marathas.utility.backend.config.JenkinsProperties;

class JenkinsServiceTest {

    @Test
    void discoversNestedJobsWhenFilteredRequestFails() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        JenkinsProperties properties = new JenkinsProperties();
        properties.setBaseUrl("http://jenkins.example");
        JenkinsService service = new JenkinsService(builder, properties);

        server.expect(request -> assertEquals("/api/json", request.getURI().getPath()))
                .andRespond(withSuccess("""
                        {"jobs":[{"name":"folder","url":"http://jenkins.example/job/folder/","color":""}]}
                        """, MediaType.APPLICATION_JSON));
        server.expect(request -> assertEquals("/job/folder/api/json", request.getURI().getPath()))
                .andRespond(withServerError());
        server.expect(request -> {
            assertEquals("/job/folder/api/json", request.getURI().getPath());
            assertEquals(null, request.getURI().getQuery());
        }).andRespond(withSuccess("""
                {"jobs":[{"name":"deploy","url":"http://jenkins.example/job/folder/job/deploy/","color":"blue"}]}
                """, MediaType.APPLICATION_JSON));
        server.expect(request -> assertEquals("/job/folder/job/deploy/api/json", request.getURI().getPath()))
                .andRespond(withSuccess("{\"name\":\"deploy\"}", MediaType.APPLICATION_JSON));
        server.expect(request -> assertEquals("/job/folder/job/deploy/api/json", request.getURI().getPath()))
                .andRespond(withSuccess("{\"name\":\"deploy\"}", MediaType.APPLICATION_JSON));

        List<Map<String, String>> jobs = service.fetchJobsFromRoot(true);

        assertEquals(2, jobs.size());
        assertEquals("folder/deploy", jobs.get(1).get("jobPath"));
        assertEquals("success", jobs.get(1).get("status"));
        server.verify();
    }
}