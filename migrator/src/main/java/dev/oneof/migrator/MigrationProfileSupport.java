package dev.oneof.migrator;

import dev.oneof.core.model.MigrationProfile;

final class MigrationProfileSupport {
    private MigrationProfileSupport() {
    }

    static boolean supportsMinecraft1211NeoForgeTo1201Forge(MigrationProfile profile) {
        return profile.source().minecraft().equals("1.21.1")
                && profile.target().minecraft().equals("1.20.1")
                && loaderMatches(profile.source().loader(), "NeoForge")
                && loaderMatches(profile.target().loader(), "Forge");
    }

    private static boolean loaderMatches(String declared, String expected) {
        if (declared == null) {
            return false;
        }
        String value = declared.strip();
        return value.equalsIgnoreCase(expected)
                || value.length() > expected.length()
                && value.regionMatches(true, 0, expected, 0, expected.length())
                && Character.isWhitespace(value.charAt(expected.length()));
    }
}
