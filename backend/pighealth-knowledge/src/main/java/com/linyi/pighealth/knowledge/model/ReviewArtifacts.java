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
    private static final int MAX_FILE_BYTES = 16 * 1024 * 1024;
    private static final int MAX_CHUNKS = 10000;

    private static byte[] read(Path output, String name) throws IOException {
        Path path = output.resolve(name);
        check(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS));
        try (var stream = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            var bytes = stream.readNBytes(MAX_FILE_BYTES + 1);
            if (bytes.length > MAX_FILE_BYTES) throw new IOException("ARTIFACT_SIZE");
            return bytes;
        }
    }

    private static void check(boolean valid) throws IOException {
        if (!valid) throw new IOException("ARTIFACT_INVALID");
    }

    private static int integer(JsonNode value) throws IOException {
        check(value.isIntegralNumber() && value.canConvertToInt());
        return value.intValue();
    }

    public static ReviewArtifacts load(ObjectMapper mapper, Path outputRoot, Path output, String input)
            throws IOException {
        // The processor may create a nested directory, but it must belong to this job.
        var root = outputRoot.toAbsolutePath().normalize();
        var directory = output.toAbsolutePath().normalize();
        check(directory.startsWith(root));
        check(Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS));
        var job = root.getParent();
        check(directory.toRealPath().equals(job.toRealPath().resolve(job.relativize(directory))));
        Map<String, byte[]> files = new LinkedHashMap<>();
        for (String name :
                List.of("manifest.json", "document.md", "quality-report.json", "chunks.jsonl"))
            files.put(name, read(directory, name));
        var reader = mapper.readerFor(JsonNode.class)
                .with(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        JsonNode manifest = reader.readValue(files.get("manifest.json"));
        JsonNode report = reader.readValue(files.get("quality-report.json"));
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
        var lines = new String(files.get("chunks.jsonl"), StandardCharsets.UTF_8)
                .lines().limit(MAX_CHUNKS + 1).toList();
        check(
                !lines.isEmpty()
                        && lines.size() <= MAX_CHUNKS
                        && lines.size() == integer(report.at("/chunks/count"))
                        && manifest.path("chunks").isArray()
                        && lines.size() == manifest.path("chunks").size());
        var chunks = new ArrayList<JsonNode>();
        for (var line : lines) {
            JsonNode node = reader.readValue(line);
            int position = chunks.size();
            var expected = manifest.path("chunks").path(position);
            check(
                    integer(node.path("ordinal")) == position
                            && integer(expected.path("ordinal")) == position
                            && node.path("id").isTextual() && !node.path("id").asText().isBlank()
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
                int from = integer(range.path("markdownStart")),
                        to = integer(range.path("markdownEnd"));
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
