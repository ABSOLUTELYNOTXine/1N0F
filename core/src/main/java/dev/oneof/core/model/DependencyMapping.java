package dev.oneof.core.model;

public record DependencyMapping(
        String sourceGroupId,
        String sourceArtifactId,
        String sourceVersion,
        String targetGroupId,
        String targetArtifactId,
        String targetVersion,
        String configuration,
        String repositoryUrl,
        String rationale
) {
    public DependencyMapping {
        configuration = configuration == null ? "" : configuration.strip();
        repositoryUrl = repositoryUrl == null ? "" : repositoryUrl.strip();
        rationale = rationale == null ? "" : rationale.replaceAll("\\s+", " ").strip();
    }

    public String sourceCoordinate() {
        return sourceGroupId + ":" + sourceArtifactId + ":" + sourceVersion;
    }

    public String targetCoordinate() {
        return targetGroupId + ":" + targetArtifactId + ":" + targetVersion;
    }

    public ForgeDependency targetDependency(String sourceConfiguration) {
        String targetConfiguration = configuration.isBlank() ? sourceConfiguration : configuration;
        return new ForgeDependency(
                targetGroupId,
                targetArtifactId,
                targetVersion,
                targetConfiguration,
                repositoryUrl
        );
    }
}
