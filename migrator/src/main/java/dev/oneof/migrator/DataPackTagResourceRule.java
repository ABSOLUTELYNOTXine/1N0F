package dev.oneof.migrator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class DataPackTagResourceRule {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern LOCATION = Pattern.compile("#?(?:[a-z0-9_.-]+:)?[a-z0-9_./-]+");
    private static final Map<String, String> TARGET_TAG_DIRECTORIES = Map.of(
            "block", "blocks",
            "item", "items",
            "entity_type", "entity_types",
            "fluid", "fluids",
            "game_event", "game_events",
            "function", "functions"
    );

    private DataPackTagResourceRule() {
    }

    static Result inspect(String resourceRelativePath, Path sourceFile) {
        String normalized = resourceRelativePath.replace('\\', '/');
        String[] segments = normalized.split("/");
        if (segments.length < 5
                || !segments[0].equals("data")
                || !segments[2].equals("tags")
                || !segments[segments.length - 1].endsWith(".json")) {
            return Result.notRecognized();
        }

        String namespace = segments[1];
        String sourceDirectory = segments[3];
        String targetDirectory = TARGET_TAG_DIRECTORIES.get(sourceDirectory);
        if (targetDirectory == null) {
            return Result.notRecognized();
        }
        if (!NAMESPACE.matcher(namespace).matches()
                || !safeRelativeSegments(segments, 4)) {
            return Result.unsupported("The tag resource path contains an invalid namespace or path segment.");
        }

        StringBuilder target = new StringBuilder("data/")
                .append(namespace)
                .append("/tags/")
                .append(targetDirectory);
        for (int index = 4; index < segments.length; index++) {
            target.append('/').append(segments[index]);
        }

        try {
            String content = Files.readString(sourceFile, StandardCharsets.UTF_8);
            JsonNode root = JSON.readTree(content);
            String problem = validateTag(root);
            if (problem != null) {
                return Result.unsupported(problem);
            }
        } catch (IOException | RuntimeException exception) {
            return Result.unsupported("The tag JSON could not be read or parsed: " + exception.getMessage());
        }

        return Result.supported(target.toString());
    }

    private static boolean safeRelativeSegments(String[] segments, int start) {
        for (int index = start; index < segments.length; index++) {
            String segment = segments[index];
            if (segment.isBlank() || segment.equals(".") || segment.equals("..")) {
                return false;
            }
        }
        return true;
    }

    private static String validateTag(JsonNode root) {
        if (root == null || !root.isObject()) {
            return "A tag file must contain a JSON object.";
        }
        Iterator<String> fieldNames = root.fieldNames();
        while (fieldNames.hasNext()) {
            String field = fieldNames.next();
            if (!field.equals("replace") && !field.equals("values")) {
                return "Tag JSON field '" + field + "' is outside the verified 1.20.1 tag schema.";
            }
        }
        if (root.has("replace") && !root.get("replace").isBoolean()) {
            return "Tag JSON 'replace' must be a boolean.";
        }
        JsonNode values = root.get("values");
        if (values == null || !values.isArray()) {
            return "Tag JSON must contain a 'values' array.";
        }

        for (int index = 0; index < values.size(); index++) {
            JsonNode entry = values.get(index);
            if (entry.isTextual()) {
                if (!isValidLocation(entry.asText())) {
                    return "Tag value at index " + index + " is not a valid resource location or tag reference.";
                }
                continue;
            }
            if (!entry.isObject()) {
                return "Tag value at index " + index + " must be a string or an optional-entry object.";
            }
            Iterator<String> entryFields = entry.fieldNames();
            while (entryFields.hasNext()) {
                String field = entryFields.next();
                if (!field.equals("id") && !field.equals("required")) {
                    return "Tag value at index " + index + " contains unsupported field '" + field + "'.";
                }
            }
            JsonNode id = entry.get("id");
            if (id == null || !id.isTextual() || !isValidLocation(id.asText())) {
                return "Tag value at index " + index + " must contain a valid string 'id'.";
            }
            JsonNode required = entry.get("required");
            if (required != null && !required.isBoolean()) {
                return "Tag value at index " + index + " has a non-boolean 'required' field.";
            }
        }
        return null;
    }

    private static boolean isValidLocation(String value) {
        return value != null && LOCATION.matcher(value).matches()
                && !value.startsWith("#")
                || value != null && value.startsWith("#")
                && LOCATION.matcher(value).matches();
    }

    record Result(boolean recognized, boolean supported, String targetRelativePath, String reason) {
        static Result notRecognized() {
            return new Result(false, false, "", "");
        }

        static Result supported(String targetRelativePath) {
            return new Result(true, true, targetRelativePath, "");
        }

        static Result unsupported(String reason) {
            return new Result(true, false, "", reason);
        }
    }
}
