package com.marathas.utility.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import com.marathas.utility.backend.config.GithubOAuthProperties;

class GithubReleaseWorkflowTest {
    private final GithubOAuthService service = new GithubOAuthService(
            RestClient.builder(), new GithubOAuthProperties(), null);

    @Test
    void previewsAndUpdatesOnlyPushAndPullRequestMasterFilters() {
        String workflow = """
                # café
                on:
                  workflow_dispatch:
                  push:
                    branches: ["master", 'develop'] # keep other branches
                  pull_request:
                    branches:
                      - 'master'
                      - release/*
                  workflow_run:
                    branches: [master]
                jobs:
                  build:
                    branches: [master]
                    env:
                      VERSION_TAG: "1.17.0-SNAPSHOT"
                """;
        String expected = workflow
                .replace("[\"master\", 'develop']", "[\"release/1.17.0\", 'develop']")
                .replace("- 'master'", "- 'release/1.17.0'")
                .replace("1.17.0-SNAPSHOT", "1.17.0");

        assertEquals(expected, service.updateDockerWorkflowForReleaseCut(workflow, "release/1.17.0"));
        assertEquals(List.of(
                Map.of("filePath", "Docker.yml", "line", "5", "field", "push.branches",
                        "currentValue", "master", "newValue", "release/1.17.0"),
                Map.of("filePath", "Docker.yml", "line", "8", "field", "pull_request.branches",
                        "currentValue", "master", "newValue", "release/1.17.0")),
                service.findDockerBranchFindings("Docker.yml", workflow, "release/1.17.0"));
    }

    @Test
    void keepsUnrelatedAndAlreadyAlignedFiltersUnchanged() {
        String workflow = """
                'on':
                  push:
                    branches: [release/1.17.0, master-old]
                  pull_request:
                    branches-ignore: [master]
                """;
        assertEquals(workflow, service.updateDockerWorkflowForReleaseCut(workflow, "release/1.17.0"));
        assertEquals(List.of(), service.findDockerBranchFindings("Docker.yml", workflow, "release/1.17.0"));
    }

    @Test
    void rejectsMalformedWorkflowInsteadOfReturningAnEmptyPreview() {
        assertThrows(ResponseStatusException.class,
                () -> service.findDockerBranchFindings("Docker.yml", "on: [", "release/1.17.0"));
    }

    @Test
    void rejectsSharedBranchAliasesRatherThanChangingOtherWorkflowSections() {
        String workflow = """
                shared: &branches [master]
                on:
                  push:
                    branches: *branches
                """;
        assertThrows(ResponseStatusException.class,
                () -> service.findDockerBranchFindings("Docker.yml", workflow, "release/1.17.0"));
    }

    @Test
    void previewsSnapshotPropertiesFromMasterWhenAFeatureBranchIsSelected() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        GithubOAuthProperties properties = new GithubOAuthProperties();
        properties.setPersonalToken("test-token");
        GithubOAuthService previewService = new GithubOAuthService(builder, properties, null);
        String featurePom = "<project><version>1.17.0-SNAPSHOT</version></project>";
        String masterPom = """
                <project>
                    <version>1.18.0-SNAPSHOT</version>
                    <properties>
                        <shared-datastore-amazons3.version>1.24.0-SNAPSHOT</shared-datastore-amazons3.version>
                        <salesforce-client.version>1.14.0-SNAPSHOT</salesforce-client.version>
                    </properties>
                </project>
                """;
        server.expect(requestTo("https://api.github.com/repos/example/repo"))
                .andRespond(withSuccess("{\"default_branch\":\"master\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.com/repos/example/repo/contents/pom.xml?ref=feature%2Ftest"))
                .andRespond(withSuccess(encodedPom(featurePom), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.com/repos/example/repo/git/trees/master?recursive=1"))
                .andRespond(withSuccess("{\"tree\":[{\"type\":\"blob\",\"path\":\"pom.xml\"}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.com/repos/example/repo/contents/pom.xml?ref=master"))
                .andRespond(withSuccess(encodedPom(masterPom), MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.github.com/repos/example/repo/contents/.github/workflows/Docker.yml?ref=master"))
                .andRespond(withSuccess("{\"content\":\"\"}", MediaType.APPLICATION_JSON));

        Map<String, Object> preview = previewService.previewReleaseCut(
                Map.of("repoFullName", "example/repo", "sourceBranch", "feature/test"));

        assertEquals("release/1.17.0", preview.get("releaseBranch"));
        assertEquals("master", preview.get("pomSourceBranch"));
        assertEquals(List.of(
                Map.of("filePath", "pom.xml", "line", "2", "field", "project.version",
                        "currentValue", "1.18.0-SNAPSHOT", "newValue", "1.17.0"),
                Map.of("filePath", "pom.xml", "line", "4", "field", "property:shared-datastore-amazons3.version",
                        "currentValue", "1.24.0-SNAPSHOT", "newValue", "1.24.0"),
                Map.of("filePath", "pom.xml", "line", "5", "field", "property:salesforce-client.version",
                        "currentValue", "1.14.0-SNAPSHOT", "newValue", "1.14.0")),
                preview.get("pomSnapshotFindings"));
        server.verify();
    }

    private String encodedPom(String pom) {
        return "{\"path\":\"pom.xml\",\"sha\":\"abc123\",\"content\":\""
                + Base64.getEncoder().encodeToString(pom.getBytes(StandardCharsets.UTF_8)) + "\"}";
    }

    @Test
    void previewsAndRemovesPropertiesInEveryPropertiesBlock() {
        String pom = """
                <project>
                    <version>1.17.0</version>
                    <properties><java.version>17</java.version></properties>
                    <profiles><profile><id>storage</id><properties>
                        <shared-datastore-amazons3.version>1.24.0-SNAPSHOT</shared-datastore-amazons3.version>
                        <salesforce-client.version>1.14.0-SNAPSHOT</salesforce-client.version>
                    </properties></profile></profiles>
                </project>
                """;

        assertEquals(List.of(
                Map.of("filePath", "pom.xml", "line", "5", "field", "property:shared-datastore-amazons3.version",
                        "currentValue", "1.24.0-SNAPSHOT", "newValue", "1.24.0"),
                Map.of("filePath", "pom.xml", "line", "6", "field", "property:salesforce-client.version",
                        "currentValue", "1.14.0-SNAPSHOT", "newValue", "1.14.0")),
                service.findPomSnapshotFindings("pom.xml", pom, null));
        assertEquals(pom.replace("1.24.0-SNAPSHOT", "1.24.0").replace("1.14.0-SNAPSHOT", "1.14.0"),
                service.removeSnapshotSuffixesFromPom(pom));
    }

    @Test
    void rejectsInvalidPomInsteadOfSilentlyOmittingPropertyFindings() {
        assertThrows(ResponseStatusException.class, () -> service.findPomSnapshotFindings(
                "pom.xml", "<project><properties><salesforce-client.version>1.14.0-SNAPSHOT", null));
    }
}
