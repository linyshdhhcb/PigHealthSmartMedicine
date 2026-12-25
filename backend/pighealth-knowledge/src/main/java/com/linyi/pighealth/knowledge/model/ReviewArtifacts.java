package com.linyi.pighealth.knowledge.model;

import static com.linyi.pighealth.knowledge.storage.KnowledgeStorage.digest;

import com.fasterxml.jackson.databind.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public record ReviewArtifacts(
        String markdown,
        String manifest,
        String report,
        String reportDigest,
        List<JsonNode> chunks,
        Map<String, byte[]> files) {
    private static byte[] read(Path output, String name) throws IOException {
        Path path = output.resolve(name);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 16777216)
            throw new IOException("ARTIFACT_SIZE");
        return Files.readAllBytes(path);
    }

    private static void check(boolean valid) throws IOException {
        if (!valid) throw new IOException("ARTIFACT_INVALID");
    }

    public static ReviewArtifacts load(ObjectMapper mapper, Path output, String input) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        for (String name :
                List.of("manifest.json", "document.md", "quality-report.json", "chunks.jsonl"))
            files.put(name, read(output, name));
        var manifest = mapper.readTree(files.get("manifest.json"));
        var report = mapper.readTree(files.get("quality-report.json"));
        check(
                input.equals(manifest.path("inputSha256").asText())
                        && input.equals(report.path("inputSha256").asText()));
        check(!manifest.path("parserFingerprint").asText().isBlank());
        check(manifest.path("parserFingerprint").equals(report.path("parserFingerprint")));
        check(report.at("/chunks/sha256").asText().equals(digest(files.get("chunks.jsonl"))));
        for (var f : files.entrySet())
            if (!f.getKey().equals("manifest.json"))
                check(
                        digest(f.getValue())
                                .equals(manifest.path("artifacts").path(f.getKey()).asText()));
        var markdown = new String(files.get("document.md"), StandardCharsets.UTF_8);
        check(!markdown.isBlank());
        var lines = new String(files.get("chunks.jsonl"), StandardCharsets.UTF_8).lines().toList();
        check(
                !lines.isEmpty()
                        && lines.size() <= 10000
                        && lines.size() == report.at("/chunks/count").asInt()
                        && lines.size() == manifest.path("chunks").size());
        var chunks = new ArrayList<JsonNode>();
        for (var line : lines) {
            var node = mapper.readTree(line);
            int position = chunks.size();
            var expected = manifest.path("chunks").path(position);
            check(
                    node.path("ordinal").asInt(-1) == position
                            && expected.path("ordinal").asInt(-1) == position
                            && node.path("id").equals(expected.path("chunkId")));
            check(
                    !node.path("text").asText().isBlank()
                            && digest(node.path("text").asText().getBytes(StandardCharsets.UTF_8))
                                    .equals(expected.path("textSha256").asText()));
            check(
                    digest(node.path("embeddingInput").asText().getBytes(StandardCharsets.UTF_8))
                                    .equals(expected.path("embeddingInputSha256").asText())
                            && node.path("embeddingInputSha256")
                                    .equals(expected.path("embeddingInputSha256")));
            check(node.path("sourceRanges").isArray() && !node.path("sourceRanges").isEmpty());
            for (var range : node.path("sourceRanges")) {
                int from = range.path("markdownStart").asInt(-1),
                        to = range.path("markdownEnd").asInt(-1);
                check(
                        from >= 0
                                && from < to
                                && to <= markdown.length()
                                && !markdown.substring(from, to).isBlank());
            }
            chunks.add(node);
        }
        return new ReviewArtifacts(
                markdown,
                manifest.toString(),
                report.toString(),
                digest(files.get("quality-report.json")),
                chunks,
                files);
    }
}
