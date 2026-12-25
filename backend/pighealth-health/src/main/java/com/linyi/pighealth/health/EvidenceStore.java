package com.linyi.pighealth.health;

import static com.linyi.pighealth.system.ApiError.*;

import com.linyi.pighealth.system.*;
import com.linyi.pighealth.system.Access.Scope;

import io.minio.*;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.security.*;
import java.util.*;

import javax.imageio.ImageIO;

@Service
@Transactional
public class EvidenceStore {
    private final FieldStore store;
    private final MinioClient client;
    private final String bucket;

    EvidenceStore(
            FieldStore store,
            @Value("${MINIO_ENDPOINT:http://127.0.0.1:19000}") String endpoint,
            @Value("${MINIO_USER:pighealth}") String user,
            @Value("${MINIO_PASSWORD:}") String password,
            @Value("${MINIO_BUCKET:muzhi-health}") String bucket) {
        this.store = store;
        this.bucket = bucket;
        client =
                password.isBlank()
                        ? null
                        : MinioClient.builder()
                                .endpoint(endpoint)
                                .credentials(user, password)
                                .build();
    }

    private String key(UUID farm, UUID file) {
        return "incidents/" + farm + "/" + file;
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NEVER)
    boolean storageConfigured() {
        return client != null;
    }

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NEVER)
    void removeRetired(UUID farm, UUID file) throws Exception {
        client.removeObject(
                RemoveObjectArgs.builder().bucket(bucket).object(key(farm, file)).build());
    }

    private String media(byte[] bytes) {
        try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(stream);
            require(readers.hasNext(), 415, "MEDIA_UNSUPPORTED");
            var reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                require(format.equals("png") || format.equals("jpeg"), 415, "MEDIA_UNSUPPORTED");
                reader.setInput(stream);
                require(
                        (long) reader.getWidth(0) * reader.getHeight(0) <= 16000000,
                        413,
                        "FILE_TOO_LARGE");
                reader.read(0);
                return "image/" + format;
            } finally {
                reader.dispose();
            }
        } catch (ApiError e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw new ApiError(415, "MEDIA_UNSUPPORTED");
        }
    }

    public Object upload(UUID farm, MultipartFile upload)
            throws IOException, NoSuchAlgorithmException {
        Scope s = store.access.farm(farm, false);
        require(client != null, 503, "STORAGE_OFFLINE");
        require(upload.getSize() > 0 && upload.getSize() <= 8388608, 413, "FILE_TOO_LARGE");
        byte[] bytes = upload.getBytes();
        String type = media(bytes);
        String digest =
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        UUID id =
                store.access.command(
                        s.user(),
                        farm,
                        digest,
                        null,
                        () -> {
                            UUID file = UUID.randomUUID();
                            store.db.update(
                                    """
                                    insert into health_file(id,farm_id,owner_id,digest,size_bytes,media_type) values(?,?,?,?,?,?)
                                    """,
                                    file,
                                    farm,
                                    s.user().id(),
                                    digest,
                                    bytes.length,
                                    type);
                            try {
                                if (!client.bucketExists(
                                        BucketExistsArgs.builder().bucket(bucket).build())) {
                                    try {
                                        client.makeBucket(
                                                MakeBucketArgs.builder().bucket(bucket).build());
                                    } catch (io.minio.errors.ErrorResponseException ex) {
                                        if (!"BucketAlreadyOwnedByYou"
                                                .equals(ex.errorResponse().code())) throw ex;
                                    }
                                }
                                client.putObject(
                                        PutObjectArgs.builder()
                                                .bucket(bucket)
                                                .object(key(farm, file))
                                                .stream(
                                                        new ByteArrayInputStream(bytes),
                                                        bytes.length,
                                                        -1)
                                                .contentType(type)
                                                .build());
                            } catch (Exception ex) {
                                throw new ApiError(503, "STORAGE_OFFLINE");
                            }
                            return file;
                        });
        // A replay of an expired upload must not hand out a dangling reference.
        require(
                !store.db
                        .queryForList(
                                "select id from health_file where farm_id=? and id=? and owner_id=?"
                                    + " for share",
                                farm,
                                id,
                                s.user().id())
                        .isEmpty(),
                410,
                "UPLOAD_EXPIRED");
        return Map.of("id", id, "digest", digest, "state", "UPLOADED", "sizeBytes", bytes.length);
    }

    void bind(Scope s, UUID incident, UUID supplement, List<UUID> files) {
        if (files == null) return;
        require(files.size() <= 6, 422, "TOO_MANY_FILES");
        for (UUID id : files)
            require(
                    store.db.update(
                                    """
                                    update health_file set incident_id=?,supplement_id=? where id=? and farm_id=? and owner_id=? and incident_id is null and execution_record_id is null
                                    """,
                                    incident,
                                    supplement,
                                    id,
                                    s.farmId(),
                                    s.user().id())
                            == 1,
                    404,
                    "NOT_FOUND");
    }

    public ResponseEntity<byte[]> content(UUID farm, UUID id) {
        var s = store.access.farm(farm, false);
        var row =
                store.one(
                        """
                        select f.media_type,f.digest,f.size_bytes,f.incident_id,f.execution_record_id from health_file f
                        where f.farm_id=? and f.id=?
                        """,
                        farm,
                        id);
        boolean invited =
                store.db.queryForObject(
                        """
                        select exists(select from active_consultation q join accessible_case k on k.id=q.case_id
                        join case_incident l on l.case_id=k.id where q.farm_id=? and q.invited_vet_id=? and l.incident_id=? and l.ended_at is null)
                        """,
                        Boolean.class,
                        farm,
                        s.user().id(),
                        row.get("incident_id"));
        if (row.get("execution_record_id") != null) {
            require(
                    store.db.queryForObject(
                            """
                            select exists(select from execution_record r join care_task_actor c on c.id=r.task_id
                            where r.id=? and c.farm_id=? and c.account_id=?)
                            """,
                            Boolean.class,
                            row.get("execution_record_id"),
                            farm,
                            s.user().id()),
                    404,
                    "NOT_FOUND");
        } else if (!invited) IncidentService.visible(store, s, (UUID) row.get("incident_id"), true);
        require(client != null, 503, "STORAGE_OFFLINE");
        int size = (int) row.get("size_bytes");
        require(size > 0 && size <= 8388608, 409, "DIGEST_MISMATCH");
        byte[] bytes;
        String digest;
        try (var stream =
                client.getObject(
                        GetObjectArgs.builder().bucket(bucket).object(key(farm, id)).build())) {
            bytes = stream.readNBytes(size + 1);
            digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new ApiError(503, "STORAGE_OFFLINE");
        }
        require(bytes.length == size && digest.equals(row.get("digest")), 409, "DIGEST_MISMATCH");
        store.access.audit(
                s.user(),
                farm,
                row.get("execution_record_id") == null
                        ? "READ_INCIDENT_FILE"
                        : "READ_EXECUTION_FILE",
                id,
                null);
        return ResponseEntity.ok()
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType((String) row.get("media_type")))
                .body(bytes);
    }
}
