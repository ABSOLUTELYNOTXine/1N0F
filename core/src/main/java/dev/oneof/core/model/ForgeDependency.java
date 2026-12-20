package dev.oneof.core.model;

public record ForgeDependency(
        String groupId,
        String artifactId,
        String version,
        String configuration,
        String repositoryUrl
) {
    public ForgeDependency {
        configuration = configuration == null || configuration.isBlank()
                ? "implementation" : configuration;
        repositoryUrl = repositoryUrl == null ? "" : repositoryUrl.strip();
    }
}
