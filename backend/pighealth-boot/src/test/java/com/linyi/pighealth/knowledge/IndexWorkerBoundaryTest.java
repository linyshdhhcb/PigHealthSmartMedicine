package com.linyi.pighealth.knowledge;

import static com.linyi.pighealth.knowledge.storage.KnowledgeStorage.digest;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.knowledge.mapper.IndexWorkerMapper;
import com.linyi.pighealth.knowledge.service.DocumentProcessingService;
import com.linyi.pighealth.knowledge.storage.KnowledgeStorage;
import com.linyi.pighealth.knowledge.worker.IndexWorker;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class IndexWorkerBoundaryTest {
    enum Output { VALID, OTHER_JOB, FRACTIONAL_ORDINAL, BLANK_ID, TRAILING_JSON, DUPLICATE_KEY }

    private final ObjectMapper json = new ObjectMapper();
    private final byte[] document = "fixture".getBytes(UTF_8);
    private final String hash = digest(document);

    @ParameterizedTest
    @EnumSource(Output.class)
    void onlyCompleteOutputFromThisJobCanEnterReview(Output output, @TempDir Path otherJob) {
        var jobs = mock(IndexWorkerMapper.class);
        var storage = mock(KnowledgeStorage.class);
        var processor = mock(DocumentProcessingService.class);
        var transaction = new TransactionTemplate(mock(PlatformTransactionManager.class));
        var worker = new IndexWorker(jobs, transaction, storage, processor, json);
        UUID job = UUID.randomUUID(), lease = UUID.randomUUID(), farm = UUID.randomUUID();
        UUID file = UUID.randomUUID(), revision = UUID.randomUUID();
        when(jobs.claimJob()).thenReturn(List.of(Map.of(
                "id", job, "worker_id", lease, "farm_id", farm, "revision_id", revision,
                "file_id", file, "extension", "txt", "content_digest", hash)));
        when(jobs.updateStage(anyString(), eq(job), eq(lease))).thenReturn(1);
        when(storage.original(farm, file, hash)).thenReturn(document);
        when(processor.process(any(), any())).thenAnswer(call -> {
            Path root = call.getArgument(1);
            Files.createDirectories(root);
            var dir = Files.createDirectory((output == Output.OTHER_JOB ? otherJob : root).resolve("sample"));
            writeFixture(dir, output);
            return CompletableFuture.completedFuture(dir);
        });

        worker.tick();

        if (output == Output.VALID) {
            verify(storage, times(4)).put(startsWith(farm + "/jobs/" + job + "/"), any());
            verify(jobs).insertChunks(eq(revision), argThat(rows -> rows.size() == 1
                    && rows.getFirst().ordinal() == 0 && rows.getFirst().body().equals("fixture")));
            verify(jobs).finishRevision("PENDING_REVIEW", job);
        } else {
            verify(jobs).failJob("INVALID_ARTIFACT", job, lease);
            verify(storage, never()).put(any(), any());
            verify(jobs, never()).insertArtifact(any(), any(), any(), any(), any(), any());
            verify(jobs, never()).insertChunks(any(), any());
            verify(jobs, never()).succeedJob(any());
        }
    }

    private void writeFixture(Path dir, Output output) throws IOException {
        String chunkId = output == Output.BLANK_ID ? " " : "one";
        var chunk = json.createObjectNode().put("id", chunkId).put("ordinal", 0).put("text", "fixture")
                .put("kind", "text").put("estimatedTokens", 1).put("embeddingInput", "fixture")
                .put("embeddingInputSha256", hash);
        chunk.putArray("headingPath");
        chunk.putArray("sourceRanges").addObject().put("markdownStart", 0).put("markdownEnd", 7);
        if (output == Output.FRACTIONAL_ORDINAL) chunk.put("ordinal", 0.5);
        var lines = json.writeValueAsBytes(chunk);
        var report = json.writeValueAsBytes(Map.of("inputSha256", hash, "parserFingerprint", "test",
                "chunks", Map.of("count", 1, "sha256", digest(lines))));
        var manifest = json.writeValueAsString(Map.of("inputSha256", hash, "parserFingerprint", "test",
                "artifacts", Map.of("document.md", hash, "chunks.jsonl", digest(lines),
                        "quality-report.json", digest(report)),
                "chunks", List.of(Map.of("ordinal", 0, "chunkId", chunkId, "textSha256", hash,
                        "embeddingInputSha256", hash))));
        if (output == Output.TRAILING_JSON) manifest += " {}";
        if (output == Output.DUPLICATE_KEY) manifest = "{\"parserFingerprint\":\"other\"," + manifest.substring(1);
        Files.writeString(dir.resolve("manifest.json"), manifest);
        Files.write(dir.resolve("quality-report.json"), report);
        Files.write(dir.resolve("chunks.jsonl"), lines);
        Files.write(dir.resolve("document.md"), document);
    }
}
