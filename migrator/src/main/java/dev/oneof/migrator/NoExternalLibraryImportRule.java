package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;
import org.eclipse.jdt.core.dom.CompilationUnit;
import org.eclipse.jdt.core.dom.ImportDeclaration;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class NoExternalLibraryImportRule {
    private static final String NEXUS_LIBRARY_PREFIX = "net.hecco.nexuslib.";

    record Result(List<String> unresolvedImports) {
        Result {
            unresolvedImports = List.copyOf(unresolvedImports);
        }
    }

    Result apply(CompilationUnit unit, MigrationProfile profile) {
        return apply(unit, profile, Set.of());
    }

    Result apply(CompilationUnit unit, MigrationProfile profile, Set<String> resolvedImports) {
        if (profile.forgeBuild() == null || !profile.forgeBuild().noExternalLibraries()) {
            return new Result(List.of());
        }
        List<String> unresolved = new ArrayList<>();
        for (Object value : unit.imports()) {
            ImportDeclaration declaration = (ImportDeclaration) value;
            String importedName = declaration.getName().getFullyQualifiedName();
            if (importedName.startsWith(NEXUS_LIBRARY_PREFIX)
                    && !resolvedImports.contains(importedName)
                    && !unresolved.contains(importedName)) {
                unresolved.add(importedName);
            }
        }
        return new Result(unresolved);
    }
}
