package com.marathas.utility.backend.service;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import com.marathas.utility.backend.config.GithubOAuthProperties;

class GithubReleaseCutBranchTest {
    private MockRestServiceServer server;
    private GithubOAuthService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        GithubOAuthProperties properties = new GithubOAuthProperties();
        properties.setPersonalToken("test-token");
        service = new GithubOAuthService(builder, properties, null);
    }

    private void expectSourceBranch() {
        server.expect(request -> assertEquals("/repos/example/repo", request.getURI().getPath()))
                .andRespond(withSuccess("{\"default_branch\":\"master\"}", MediaType.APPLICATION_JSON));
        server.expect(request -> assertEquals("/repos/example/repo/git/ref/heads/master", request.getURI().getPath()))
                .andRespond(withSuccess("{\"object\":{\"sha\":\"abc123\"}}", MediaType.APPLICATION_JSON));
    }

    @Test
    void createsTheRequestedCutBranch() {
        expectSourceBranch();
        server.expect(content().json("{\"ref\":\"refs/heads/feature/cut-1\",\"sha\":\"abc123\"}"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertEquals("feature/cut-1", service.createUniqueReleaseCutBranch("example/repo", "master", "feature/cut-1"));
        server.verify();
    }

    @Test
    void createsANewSuffixedBranchWhenRequestedBranchExists() {
        expectSourceBranch();
        server.expect(content().json("{\"ref\":\"refs/heads/feature/cut-1\",\"sha\":\"abc123\"}"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"Reference already exists\"}"));
        expectSourceBranch();
        server.expect(jsonPath("$.ref", startsWith("refs/heads/feature/cut-1-")))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        String result = service.createUniqueReleaseCutBranch("example/repo", "master", "feature/cut-1");

        assertTrue(result.matches("feature/cut-1-[0-9a-f]{8}"));
        server.verify();
    }

    @Test
    void preservesOtherGithubErrorsWithoutRetrying() {
        expectSourceBranch();
        server.expect(content().json("{\"ref\":\"refs/heads/feature/cut-1\",\"sha\":\"abc123\"}"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"message\":\"Invalid reference name\"}"));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.createUniqueReleaseCutBranch("example/repo", "master", "feature/cut-1"));

        assertEquals(422, error.getStatusCode().value());
        server.verify();
    }
}
