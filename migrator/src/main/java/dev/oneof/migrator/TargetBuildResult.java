package dev.oneof.migrator;

import java.nio.file.Path;

public record TargetBuildResult(
        Status status,
        Path jarFile,
        Path buildLog,
        String javaVersion,
        String message
) {
    public TargetBuildResult {
        status = status == null ? Status.FAILED : status;
        javaVersion = javaVersion == null ? "" : javaVersion;
        message = message == null ? "" : message;
    }

    public boolean built() {
        return status == Status.BUILT && jarFile != null;
    }

    static TargetBuildResult failed(Path buildLog, String javaVersion, String message) {
        return new TargetBuildResult(Status.FAILED, null, buildLog, javaVersion, message);
    }

    public enum Status {
        BUILT,
        FAILED
    }
}
