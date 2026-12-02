package com.marathas.utility.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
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
}
