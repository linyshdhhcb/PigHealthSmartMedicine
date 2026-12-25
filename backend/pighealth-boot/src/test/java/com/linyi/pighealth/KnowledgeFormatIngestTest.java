package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.knowledge.storage.KnowledgeFormats;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.util.*;

@SpringBootTest(properties = {"jdocindex.directory=target/format-test-index", "pighealth.ingest.interval-ms=300"})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_INGEST_TEST", matches = "true")
class KnowledgeFormatIngestTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    private byte[] fixture(String path) throws Exception {
        try (var in = getClass().getResourceAsStream("/knowledge-formats/" + path)) {
            assertThat(in).as(path).isNotNull();
            return in.readAllBytes();
        }
    }

    @Test
    void everyAdvertisedFormatUploadsChunksAndPreviewsOriginal() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class)).startsWith("muzhi_qa_");
        var c = new FarmAccessTest();
        c.mvc = mvc;
        c.db = db;
        c.json = json;
        c.setup();
        c.send("GET", "/platform/knowledge-formats", null, 401);
        c.sign("staff");
        c.send("GET", "/platform/knowledge-formats", null, 403);
        String token = c.sign("admin");
        var manifest = c.send("GET", "/platform/knowledge-formats", null, 200);
        assertThat(manifest.path("maxBytes").asInt()).isEqualTo(8388608);
        assertThat(manifest.path("formats").size()).isEqualTo(KnowledgeFormats.manifest().formats().size());
        String base = c.post("/platform/knowledge-bases", Map.of(
                "code", "FMT"+c.suffix, "title", "Synthetic format QA", "audience", "ALL")).asText();
        for (var f : KnowledgeFormats.manifest().formats()) {
            String ext = f.extension();
            byte[] bytes = fixture("sample."+ext);
            var uploaded = mvc.perform(multipart("/api/v1/platform/files")
                .file(new MockMultipartFile("file", "sample."+ext, f.contentType(), bytes))
                .param("knowledge", "true").header("Authorization", "Bearer "+token)
                .header("X-Context-Version", 1).header("Idempotency-Key", UUID.randomUUID().toString()))
                .andReturn().getResponse();
            assertThat(uploaded.getStatus()).as(ext).isEqualTo(200);
            var upload = json.readTree(uploaded.getContentAsByteArray());
            String id = upload.path("id").asText();
            var preview = mvc.perform(get("/api/v1/platform/knowledge-files/"+id+"/content")
                .param("preview","true").param("encoding","base64").header("Authorization","Bearer "+token)
                .header("X-Context-Version",1)).andReturn().getResponse();
            assertThat(preview.getStatus()).as(ext).isEqualTo(200);
            var payload = json.readTree(preview.getContentAsByteArray());
            assertThat(payload.path("contentType").asText()).isEqualTo(f.contentType());
            assertThat(payload.path("sha256").asText()).isEqualTo(upload.path("digest").asText());
            assertThat(payload.path("data").binaryValue()).isEqualTo(bytes);
            var raw = mvc.perform(get("/api/v1/platform/knowledge-files/"+id+"/content")
                .param("preview","true").header("Authorization","Bearer "+token)
                .header("X-Context-Version",1)).andReturn().getResponse();
            assertThat(raw.getStatus()).as(ext).isEqualTo(200);
            String rawType = "pdf".equals(f.previewMode()) ? "application/pdf"
                : Set.of("text","markdown","csv","rtf").contains(f.previewMode()) ? "text/plain" : "application/octet-stream";
            assertThat(raw.getContentType()).startsWith(rawType);
            assertThat(raw.getHeader("Content-Disposition")).isNull();
            assertThat(raw.getHeader("Content-Security-Policy")).contains("sandbox","default-src 'none'");
            assertThat(raw.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(raw.getContentAsByteArray()).isEqualTo(bytes);
            var downloaded = mvc.perform(get("/api/v1/platform/knowledge-files/"+id+"/content")
                .header("Authorization","Bearer "+token).header("X-Context-Version",1))
                .andReturn().getResponse();
            assertThat(downloaded.getStatus()).as(ext).isEqualTo(200);
            assertThat(downloaded.getContentAsByteArray()).isEqualTo(bytes);
            assertThat(downloaded.getHeader("Content-Disposition")).startsWith("attachment;");
            var job = c.send("POST","/platform/knowledge-bases/"+base+"/revisions",
                Map.of("fileId",id,"sourceKey","qa-"+ext,"title","Synthetic "+ext),202);
            String path = "/platform/index-jobs/"+job.path("jobId").asText();
            var status = c.send("GET",path,null,200);
            long deadline = System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(60);
            while (!Set.of("SUCCEEDED","FAILED").contains(status.path("state").asText()) && System.nanoTime()<deadline) {
                Thread.sleep(400);
                status = c.send("GET",path,null,200);
            }
            assertThat(status.path("state").asText()).as(ext+" "+status.path("errorCode")).isEqualTo("SUCCEEDED");
            UUID revision = UUID.fromString(status.path("revisionId").asText());
            assertThat(db.queryForObject("select status from document_revision where id=?",String.class,revision)).isEqualTo("PENDING_REVIEW");
            assertThat(db.queryForObject("select count(*) from knowledge_chunk where revision_id=?",Integer.class,revision)).isPositive();
            assertThat(db.queryForObject("select markdown from document_artifact where revision_id=?",String.class,revision)).contains("3917");
            assertThat(db.queryForObject("select extraction_profile from document_revision where id=?",String.class,revision))
                .isEqualTo("jdocindex-0.1.1/default/"+ext);
        }
        // All negative fixtures are generated/synthetic and should fail before MinIO/DB writes.
        int before = db.queryForObject("select count(*) from knowledge_file",Integer.class);
        for (String bad : List.of("fake.docx","fake.pdf","bad.json","bad.xml","bad.yaml","bad.csv",
                "bad.html","bad.rtf","fake.txt","xlsx-as.docx","traversal.docx","bomb.docx",
                "external.docx","duplicate.docx","symlink.docx","many.docx")) {
            byte[] bytes = fixture("negative/"+bad);
            var response = mvc.perform(multipart("/api/v1/platform/files")
                .file(new MockMultipartFile("file",bad,"application/octet-stream",bytes))
                .param("knowledge","true").header("Authorization","Bearer "+token)
                .header("X-Context-Version",1).header("Idempotency-Key",UUID.randomUUID().toString()))
                .andReturn().getResponse();
            assertThat(response.getStatus()).as(bad).isEqualTo(415);
        }
        assertThat(db.queryForObject("select count(*) from knowledge_file",Integer.class)).isEqualTo(before);
    }
}

