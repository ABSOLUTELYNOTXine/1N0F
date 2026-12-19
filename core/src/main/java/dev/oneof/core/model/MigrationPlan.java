package dev.oneof.core.model;

import java.util.List;

public record MigrationPlan(
        String profileId,
        String profileName,
        int scannedFiles,
        int javaFiles,
        int candidateFiles,
        int knownMappings,
        List<MigrationFinding> findings
) {
    public MigrationPlan {
        findings = List.copyOf(findings);
    }

    public long blockerCount() {
        return findings.stream().filter(finding -> finding.severity() == MigrationFinding.Severity.BLOCKER).count();
    }

    public long warningCount() {
        return findings.stream().filter(finding -> finding.severity() == MigrationFinding.Severity.WARNING).count();
    }
}
