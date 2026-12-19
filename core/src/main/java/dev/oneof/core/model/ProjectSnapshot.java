package dev.oneof.core.model;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public record ProjectSnapshot(
        Path root,
        Instant scannedAt,
        List<ProjectFile> files,
        List<ModuleModel> modules,
        List<ScanIssue> issues
) {
    public ProjectSnapshot {
        files = List.copyOf(files);
        modules = List.copyOf(modules);
        issues = List.copyOf(issues);
    }

    public Map<FileKind, Long> countsByKind() {
        return files.stream().collect(Collectors.groupingBy(ProjectFile::kind, Collectors.counting()));
    }

    public long javaFileCount() {
        return files.stream().filter(file -> file.kind() == FileKind.JAVA).count();
    }
}
