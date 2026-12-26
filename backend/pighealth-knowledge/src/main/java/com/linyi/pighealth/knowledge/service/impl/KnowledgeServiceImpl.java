package com.linyi.pighealth.knowledge.service.impl;

import com.linyi.pighealth.knowledge.storage.KnowledgeFormats;
import com.linyi.pighealth.knowledge.service.KnowledgeService;
import com.linyi.pighealth.knowledge.service.OriginalFileResponse;


import com.linyi.pighealth.knowledge.dto.KnowledgeRequests.Base;
import com.linyi.pighealth.knowledge.dto.KnowledgeRequests.Revision;

import com.linyi.pighealth.knowledge.storage.KnowledgeStorage;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.exception.ApiError;

import org.springframework.http.*;
import com.linyi.pighealth.knowledge.mapper.KnowledgeServiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@Service
@Transactional
public class KnowledgeServiceImpl implements KnowledgeService {


    private final Access access;
    private final KnowledgeServiceMapper mapper;
    private final KnowledgeStorage storage;

    public KnowledgeServiceImpl(Access access, KnowledgeServiceMapper mapper, KnowledgeStorage storage) {
        this.access = access;
        this.mapper = mapper;
        this.storage = storage;
    }

    @Override
    public Access.User manager(UUID farm, boolean write) {
        if (farm == null) return access.platform();
        var scope = access.farm(farm, write);
        access.requireWeb(scope.user());
        scope.manage();
        return scope.user();
    }

    private Map<String,Object> oneRows(List<Map<String,Object>> rows) {
        return rows.stream().findFirst().orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    @Override
    public Object upload(UUID farm, MultipartFile file) throws java.io.IOException {
        var actor = manager(farm, true);
        require(file != null && file.getSize() > 0 && file.getSize() <= KnowledgeFormats.MAX_BYTES,
                422, "DOCUMENT_SIZE");
        byte[] bytes;
        try (var input = file.getInputStream()) {
            bytes = input.readNBytes(KnowledgeFormats.MAX_BYTES + 1);
        }
        var ext = KnowledgeStorage.check(file.getOriginalFilename(), bytes);
        String digest = KnowledgeStorage.digest(bytes);
        var id =
                access.command(
                        actor,
                        farm,
                        digest + ext,
                        null,
                        () -> {
                            UUID key = UUID.randomUUID();
                            storage.put(KnowledgeStorage.key(farm, key), bytes);
                            mapper.insertFile(key, farm, actor.id(), digest, bytes.length, ext);
                            return key;
                        });
        return Map.of("id", id, "digest", digest, "sizeBytes", bytes.length);
    }

    @Override
    public ResponseEntity<?> download(UUID farm, UUID id, boolean preview, String encoding) {
        var user = manager(farm, false);
        var file =
                oneRows(mapper.findFile(farm, id));
        var bytes = storage.original(farm, id, (String) file.get("digest"));
        access.audit(user, farm, "DOWNLOAD_KNOWLEDGE_FILE", id, null);
        return OriginalFileResponse.build(id, (String) file.get("extension"), (String) file.get("digest"), bytes, preview, encoding);
    }

    @Override
    public KnowledgeFormats.Manifest formats(UUID farm) {
        manager(farm, false);
        return KnowledgeFormats.manifest();
    }

    @Override
    public Object bases(UUID farm) {
        manager(farm, false);
        return mapper.findBases(farm);
    }

    @Override
    public UUID create(UUID farm, Base input) {
        var actor = manager(farm, true);
        return access.command(
                actor,
                farm,
                input,
                null,
                () -> {
                    require(
                            Set.of("ALL", "VET").contains(field(input.audience(), 12)),
                            422,
                            "INVALID_AUDIENCE");
                    return mapper.insertBase(farm, code(input.code()), field(input.title(), 120), input.audience(), actor.id());
                });
    }

    @Override
    public Object revisions(UUID farm, UUID base) {
        manager(farm, false);
        oneRows(mapper.findBase(base, farm));
        return mapper.findRevisions(farm, base);
    }

    @Override
    public UUID metadata(UUID farm, UUID id, com.linyi.pighealth.knowledge.dto.KnowledgeRequests.Metadata input) {
        var actor = manager(farm, true);
        long version = access.version();
        String topic = field(input.topic(), 60);
        return access.command(actor, farm, List.of(id, version, topic, Objects.toString(input.validUntil(),"")), null, () -> {
            require(mapper.classify(farm,id,version,topic,input.validUntil()) == 1,412,"VERSION_MISMATCH");
            return id;
        });
    }

    private Object receipt(UUID farm, UUID job) {
        var row = oneRows(mapper.findReceipt(farm, job));
        row.put(
                "statusUrl",
                "/api/v1/" + (farm == null ? "platform" : "farms/" + farm) + "/index-jobs/" + job);
        return row;
    }

    @Override
    public Object register(UUID farm, UUID base, Revision input) {
        var actor = manager(farm, true);
        var job =
                access.command(
                        actor,
                        farm,
                        input,
                        null,
                        () -> {
                            oneRows(mapper.lockBase(base, farm));
                            var f =
                                    oneRows(mapper.findOwnedFile(input.fileId(), farm, actor.id()));
                            var source =
                                    mapper.upsertSource(farm, base, field(input.sourceKey(), 120));
                            var profile = "jdocindex-0.1.1/default/" + f.get("extension");
                            var existing =
                                    mapper.findExistingJob(source, (String) f.get("digest"), profile);
                            if (!existing.isEmpty()) return existing.getFirst();
                            capacity();
                            UUID revision =
                                    mapper.insertRevision(farm, source, field(input.title(), 160), input.fileId(), (String) f.get("digest"), profile, actor.id());
                            return mapper.insertJob(farm, revision);
                        });
        return receipt(farm, job);
    }

    private void capacity() {
        mapper.lockCapacity();
        require(
                mapper.hasCapacity(),
                429,
                "INDEX_BUSY");
    }

    @Override
    public Object job(UUID farm, UUID id) {
        manager(farm, false);
        var row = oneRows(mapper.findJob(farm, id));
        var revision = row.get("revisionId");
        row.put(
                "history",
                mapper.findJobHistory((UUID) revision));
        if ("SUCCEEDED".equals(row.get("state"))) {
            row.putAll(
                    oneRows(mapper.findArtifact(id)));
            row.put(
                    "chunks",
                    mapper.findChunks((UUID) revision));
        }
        return row;
    }

    @Override
    public Object retry(UUID farm, UUID id) {
        var actor = manager(farm, true);
        return receipt(
                farm,
                access.command(
                        actor,
                        farm,
                        id,
                        null,
                        () -> {
                            var j = oneRows(mapper.lockJob(farm, id));
                            require(
                                    (long) j.get("rowVersion") == access.version(),
                                    412,
                                    "VERSION_MISMATCH");
                            require((boolean) j.get("retryable"), 409, "NOT_RETRYABLE");
                            capacity();
                            mapper.markProcessing((UUID) j.get("revisionId"));
                            return mapper.retryJob(farm, (UUID) j.get("revisionId"), (int) j.get("attempt") + 1);
                        }));
    }
}
