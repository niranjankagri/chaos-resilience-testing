package com.niranjankagri.checkout.chaos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import tools.jackson.databind.json.JsonMapper;

/** Reads and writes scenario results as JSON files, one per scenario. */
public final class Results {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private Results() {
    }

    public static void write(Path dir, ScenarioResult result) throws IOException {
        Files.createDirectories(dir);
        Files.writeString(dir.resolve(result.id() + ".json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result), StandardCharsets.UTF_8);
    }

    /** Every result in the folder, sorted by file name. */
    public static List<ScenarioResult> readAll(Path dir) throws IOException {
        List<ScenarioResult> results = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return results;
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                results.add(JSON.readValue(Files.readString(file, StandardCharsets.UTF_8), ScenarioResult.class));
            }
        }
        return results;
    }
}
