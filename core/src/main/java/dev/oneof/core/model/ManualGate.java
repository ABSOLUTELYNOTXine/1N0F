package dev.oneof.core.model;

import java.util.List;

public record ManualGate(String id, String title, String classification, List<String> identifiers, String explanation) {
    public ManualGate {
        identifiers = List.copyOf(identifiers);
    }
}
