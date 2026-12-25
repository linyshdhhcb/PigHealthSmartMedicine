package com.linyi.pighealth.knowledge.storage;

import static com.linyi.pighealth.system.exception.ApiError.*;

import com.linyi.pighealth.system.exception.ApiError;

import io.minio.*;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

@Component
public class KnowledgeStorage {
    private final MinioClient client;
    private final String bucket;

    public KnowledgeStorage(
            @Value("${MINIO_ENDPOINT:http://127.0.0.1:19000}") String endpoint,
            @Value("${MINIO_USER:pighealth}") String user,
            @Value("${MINIO_PASSWORD:}") String password,
            @Value("${KNOWLEDGE_BUCKET:muzhi-knowledge}") String bucket) {
        this.bucket = bucket;
        client =
                password.isBlank()
                        ? null
                        : MinioClient.builder()
                                .endpoint(endpoint)
                                .credentials(user, password)
                                .build();
    }

    public static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String check(String filename, byte[] bytes) {
        require(bytes.length > 0 && bytes.length <= 8388608, 422, "DOCUMENT_SIZE");
        String name = field(filename, 255).toLowerCase(Locale.ROOT);
        require(
                !name.contains("/") && !name.contains("\\") && !name.contains(":"),
                422,
                "INVALID_FILENAME");
        if (name.endsWith(".pdf")
                && new String(bytes, 0, Math.min(bytes.length, 5), StandardCharsets.US_ASCII)
                        .equals("%PDF-")) return "pdf";
        if (name.endsWith(".txt") || name.endsWith(".md")) {
            var text = new String(bytes, StandardCharsets.UTF_8);
            require(
                    !text.isBlank()
                            && !text.contains("\0")
                            && Arrays.equals(bytes, text.getBytes(StandardCharsets.UTF_8)),
                    415,
                    "INVALID_DOCUMENT");
            return name.endsWith(".txt") ? "txt" : "md";
        }
        throw new ApiError(415, "INVALID_DOCUMENT");
    }

    public static String key(UUID farm, UUID file) {
        return (farm == null ? "public" : farm.toString()) + "/original/" + file;
    }

    public void put(String key, byte[] bytes) {
        require(client != null, 503, "STORAGE_OFFLINE");
        try {
            if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                try {
                    client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                } catch (io.minio.errors.ErrorResponseException e) {
                    if (!"BucketAlreadyOwnedByYou".equals(e.errorResponse().code())) throw e;
                }
            }
            client.putObject(
                    PutObjectArgs.builder().bucket(bucket).object(key).stream(
                                    new ByteArrayInputStream(bytes), bytes.length, -1)
                            .build());
        } catch (Exception e) {
            throw new ApiError(503, "STORAGE_OFFLINE");
        }
    }

    public byte[] original(UUID farm, UUID file, String digest) {
        require(client != null, 503, "STORAGE_OFFLINE");
        byte[] bytes;
        try (var in =
                client.getObject(
                        GetObjectArgs.builder().bucket(bucket).object(key(farm, file)).build())) {
            bytes = in.readNBytes(8388609);
        } catch (Exception e) {
            throw new ApiError(503, "STORAGE_OFFLINE");
        }
        require(bytes.length <= 8388608 && digest(bytes).equals(digest), 409, "DIGEST_MISMATCH");
        return bytes;
    }
}
