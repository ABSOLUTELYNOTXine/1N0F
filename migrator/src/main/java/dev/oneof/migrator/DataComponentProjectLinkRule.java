package dev.oneof.migrator;

import dev.oneof.core.model.MigrationFinding;
import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.compiler.IProblem;
import org.eclipse.jdt.core.dom.AST;
import org.eclipse.jdt.core.dom.ASTParser;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.rewrite.ASTRewrite;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

final class DataComponentProjectLinkRule {
    List<MigrationFinding> analyze(List<SourceFile> sourceFiles, MigrationProfile profile) {
        return analyzeProject(sourceFiles, profile).findings();
    }

    Analysis analyzeProject(List<SourceFile> sourceFiles, MigrationProfile profile) {
        if (!MigrationProfileSupport.supportsMinecraft1211NeoForgeTo1201Forge(profile)
                || sourceFiles.isEmpty()) {
            return Analysis.empty();
        }

        List<ParsedSource> parsedSources = new ArrayList<>();
        List<LocatedRegistration> locatedRegistrations = new ArrayList<>();
        Map<String, List<String>> registrationUnresolvedBySource = new HashMap<>();
        DataComponentRegistrationRule registrationRule = new DataComponentRegistrationRule();

        for (SourceFile sourceFile : sourceFiles) {
            CompilationUnit unit = parse(sourceFile, profile);
            if (unit == null) {
                continue;
            }
            parsedSources.add(new ParsedSource(sourceFile, unit));
            DataComponentRegistrationRule.Result registrationResult = registrationRule.apply(unit, profile);
            registrationUnresolvedBySource.put(sourceFile.relativePath(), registrationResult.unresolvedApis());
            for (DataComponentRegistrationRule.Registration registration : registrationResult.registrations()) {
                locatedRegistrations.add(new LocatedRegistration(sourceFile.relativePath(), registration));
            }
        }

        if (locatedRegistrations.isEmpty()) {
            return new Analysis(List.of(), List.of(), Map.of(), Set.of());
        }

        List<DataComponentRegistrationRule.Registration> allRegistrations = locatedRegistrations.stream()
                .map(LocatedRegistration::registration)
                .toList();
        Map<DataComponentRegistrationRule.Registration, List<LocatedAccess>> linkedAccesses =
                new IdentityHashMap<>();
        for (LocatedRegistration located : locatedRegistrations) {
            linkedAccesses.put(located.registration(), new ArrayList<>());
        }

        List<MigrationFinding> findings = new ArrayList<>();
        DataComponentUsageRule usageRule = new DataComponentUsageRule();
        Map<String, List<String>> usageUnresolvedBySource = new HashMap<>();
        for (ParsedSource parsed : parsedSources) {
            DataComponentUsageRule.Result usageResult =
                    usageRule.apply(parsed.unit(), profile, allRegistrations);
            usageUnresolvedBySource.put(parsed.sourceFile().relativePath(), usageResult.unresolvedApis());

            for (DataComponentUsageRule.CustomAccess access : usageResult.customAccesses()) {
                List<LocatedAccess> accesses = linkedAccesses.get(access.registration());
                if (accesses != null) {
                    accesses.add(new LocatedAccess(parsed.sourceFile().relativePath(), access));
                }
            }

            usageResult.unresolvedApis().stream()
                    .filter(message -> message.startsWith("Ambiguous custom DataComponent reference "))
                    .forEach(message -> findings.add(new MigrationFinding(
                            MigrationFinding.Severity.BLOCKER,
                            "DATA_COMPONENT_ACCESS_AMBIGUOUS",
                            message,
                            parsed.sourceFile().relativePath(),
                            extractAmbiguousSymbol(message)
                    )));
            usageResult.unresolvedApis().stream()
                    .filter(message -> message.startsWith("Custom DataComponent holder name ")
                            && message.contains(" is shadowed"))
                    .forEach(message -> findings.add(new MigrationFinding(
                            MigrationFinding.Severity.BLOCKER,
                            "DATA_COMPONENT_ACCESS_SHADOWED",
                            message,
                            parsed.sourceFile().relativePath(),
                            extractShadowedSymbol(message)
                    )));
        }

        Map<String, List<DataComponentUsageRule.CustomAccess>> accessesByOwnerSource = new HashMap<>();
        for (LocatedRegistration located : locatedRegistrations) {
            List<LocatedAccess> accesses = linkedAccesses.getOrDefault(located.registration(), List.of());
            if (accesses.isEmpty()) {
                continue;
            }
            List<DataComponentUsageRule.CustomAccess> ownedAccesses =
                    accessesByOwnerSource.computeIfAbsent(located.relativePath(), ignored -> new ArrayList<>());
            accesses.stream().map(LocatedAccess::access).forEach(ownedAccesses::add);
        }

        List<String> projectUnresolved = new ArrayList<>();
        registrationUnresolvedBySource.values().forEach(projectUnresolved::addAll);
        usageUnresolvedBySource.values().forEach(projectUnresolved::addAll);

        Set<String> convertedRegistrationKeys = new java.util.HashSet<>();
        for (ParsedSource parsed : parsedSources) {
            List<DataComponentRegistrationRule.Registration> localRegistrations = locatedRegistrations.stream()
                    .filter(located -> located.relativePath().equals(parsed.sourceFile().relativePath()))
                    .map(LocatedRegistration::registration)
                    .toList();
            if (localRegistrations.isEmpty()) {
                continue;
            }
            List<DataComponentUsageRule.CustomAccess> linked =
                    accessesByOwnerSource.getOrDefault(parsed.sourceFile().relativePath(), List.of());
            DataComponentNbtRule.Result conversion = new DataComponentNbtRule().apply(
                    parsed.unit(),
                    profile,
                    localRegistrations,
                    linked,
                    projectUnresolved,
                    ASTRewrite.create(parsed.unit().getAST())
            );
            if (conversion.specializedApisHandled() && conversion.unresolvedApis().isEmpty()) {
                convertedRegistrationKeys.addAll(conversion.convertedRegistrationKeys());
            }
        }

        for (LocatedRegistration located : locatedRegistrations) {
            DataComponentRegistrationRule.Registration registration = located.registration();
            if (registration.fieldName().isBlank()) {
                continue;
            }

            List<LocatedAccess> accesses = linkedAccesses.getOrDefault(registration, List.of());
            if (accesses.isEmpty()) {
                findings.add(new MigrationFinding(
                        MigrationFinding.Severity.WARNING,
                        "DATA_COMPONENT_REGISTRATION_NO_ACCESS",
                        "Registered custom Data Component " + registration.displayName()
                                + " with ID " + registration.id()
                                + " has no ItemStack access matched across the selected Java source set. "
                                + "This does not prove the component is unused; wrappers, generated sources, "
                                + "reflection or non-Java callers may exist. Persistence codec="
                                + registration.persistentCodec() + "; network codec=" + registration.networkCodec() + ".",
                        located.relativePath(),
                        registration.displayName() + " -> " + registration.id()
                ));
                continue;
            }

            if (convertedRegistrationKeys.contains(DataComponentNbtSupport.registrationKey(registration))) {
                continue;
            }

            accesses.sort(Comparator.comparing(LocatedAccess::relativePath)
                    .thenComparingInt(access -> access.access().line())
                    .thenComparing(access -> access.access().operation()));
            String usageSummary = accesses.stream()
                    .map(access -> access.relativePath() + ":" + access.access().line()
                            + " ItemStack." + access.access().operation())
                    .distinct()
                    .collect(Collectors.joining("; "));
            findings.add(new MigrationFinding(
                    MigrationFinding.Severity.BLOCKER,
                    "DATA_COMPONENT_PROJECT_LINKED",
                    "Project-wide custom Data Component link: " + registration.displayName()
                            + " -> " + registration.id()
                            + "; persistence codec=" + registration.persistentCodec()
                            + "; network codec=" + registration.networkCodec()
                            + ". Linked ItemStack access sites (" + accesses.size() + "): " + usageSummary
                            + ". The project-wide NBT preflight did not accept this complete registration/access set. "
                            + "Review the codec, field/holder shape, shadowing, unsupported access overloads and cross-file references.",
                    located.relativePath(),
                    registration.displayName() + " -> " + registration.id()
            ));
        }

        return new Analysis(findings, allRegistrations, accessesByOwnerSource, convertedRegistrationKeys);
    }

    private static CompilationUnit parse(SourceFile sourceFile, MigrationProfile profile) {
        ASTParser parser = ASTParser.newParser(AST.getJLSLatest());
        parser.setKind(ASTParser.K_COMPILATION_UNIT);
        parser.setSource(sourceFile.source().toCharArray());
        parser.setUnitName(sourceFile.relativePath());
        Map<String, String> options = JavaCore.getOptions();
        JavaCore.setComplianceOptions(Integer.toString(profile.javaSource()), options);
        parser.setCompilerOptions(options);
        CompilationUnit unit = (CompilationUnit) parser.createAST(null);
        for (IProblem problem : unit.getProblems()) {
            if (problem.isError()) {
                return null;
            }
        }
        return unit;
    }

    private static String extractAmbiguousSymbol(String message) {
        int start = message.indexOf("reference ");
        int end = message.indexOf(" at line", start + "reference ".length());
        if (start < 0 || end < 0) {
            return "";
        }
        return message.substring(start + "reference ".length(), end);
    }

    private static String extractShadowedSymbol(String message) {
        int start = message.indexOf("holder name ") + "holder name ".length();
        int end = message.indexOf(" is shadowed", start);
        if (start < "holder name ".length() || end < 0) {
            return "";
        }
        return message.substring(start, end);
    }

    record SourceFile(String relativePath, String source) {
    }

    record Analysis(
            List<MigrationFinding> findings,
            List<DataComponentRegistrationRule.Registration> registrations,
            Map<String, List<DataComponentUsageRule.CustomAccess>> accessesByOwnerSource,
            Set<String> convertedRegistrationKeys
    ) {
        Analysis {
            findings = List.copyOf(findings);
            registrations = List.copyOf(registrations);
            Map<String, List<DataComponentUsageRule.CustomAccess>> accessCopy = new HashMap<>();
            accessesByOwnerSource.forEach((path, accesses) -> accessCopy.put(path, List.copyOf(accesses)));
            accessesByOwnerSource = Map.copyOf(accessCopy);
            convertedRegistrationKeys = Set.copyOf(convertedRegistrationKeys);
        }

        static Analysis empty() {
            return new Analysis(List.of(), List.of(), Map.of(), Set.of());
        }
    }

    private record ParsedSource(SourceFile sourceFile, CompilationUnit unit) {
    }

    private record LocatedRegistration(
            String relativePath,
            DataComponentRegistrationRule.Registration registration
    ) {
    }

    private record LocatedAccess(
            String relativePath,
            DataComponentUsageRule.CustomAccess access
    ) {
    }
}
