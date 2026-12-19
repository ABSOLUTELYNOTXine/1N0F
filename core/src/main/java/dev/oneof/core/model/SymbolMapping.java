package dev.oneof.core.model;

public record SymbolMapping(String source, String target, String classification, String explanation) {
    public String sourceSimpleName() {
        return simpleName(source);
    }

    public String targetSimpleName() {
        return simpleName(target);
    }

    private static String simpleName(String value) {
        int separator = value.lastIndexOf('.');
        return separator < 0 ? value : value.substring(separator + 1);
    }
}
