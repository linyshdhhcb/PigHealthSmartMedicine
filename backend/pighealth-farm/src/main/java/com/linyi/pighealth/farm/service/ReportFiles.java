package com.linyi.pighealth.farm.service;

import com.linyi.pighealth.system.exception.ApiError;

import io.minio.*;

import org.springframework.beans.factory.annotation.Value;
import com.linyi.pighealth.farm.mapper.ReportFilesMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class ReportFiles {
    private final MinioClient client;
    private final String bucket;
    private final ReportFilesMapper mapper;

    public ReportFiles(
            ReportFilesMapper mapper,
            @Value("${MINIO_ENDPOINT:http://127.0.0.1:19000}") String url,
            @Value("${MINIO_USER:pighealth}") String user,
            @Value("${MINIO_PASSWORD:}") String password,
            @Value("${MINIO_BUCKET:muzhi-health}") String bucket) {
        this.mapper = mapper;
        this.bucket = bucket;
        client =
                password.isBlank()
                        ? null
                        : MinioClient.builder().endpoint(url).credentials(user, password).build();
    }

    public void put(UUID id, byte[] bytes) {
        try {
            if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                try {
                    client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                } catch (io.minio.errors.ErrorResponseException e) {
                    if (!"BucketAlreadyOwnedByYou".equals(e.errorResponse().code())) throw e;
                }
            }
            client.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucket)
                            .object("exports/" + id)
                            .contentType("text/csv")
                            .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
                            .build());
        } catch (Exception e) {
            throw new ApiError(503, "EXPORT_STORAGE_UNAVAILABLE");
        }
    }

    public static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public byte[] read(UUID id, int size, String digest) {
        byte[] bytes;
        try (var stream =
                client.getObject(
                        GetObjectArgs.builder().bucket(bucket).object("exports/" + id).build())) {
            bytes = stream.readNBytes(size + 1);
        } catch (Exception e) {
            throw new ApiError(503, "EXPORT_STORAGE_UNAVAILABLE");
        }
        if (bytes.length != size || !digest(bytes).equals(digest))
            throw new ApiError(409, "DIGEST_MISMATCH");
        return bytes;
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 30000)
    public void cleanup() {
        mapper.expireOrCancel();
        mapper.redactFilters();
        if (client == null) return;
        for (UUID id :
                mapper.findExpiredObjects()) {
            try {
                client.removeObject(
                        RemoveObjectArgs.builder().bucket(bucket).object("exports/" + id).build());
            } catch (Exception e) {
                continue;
            }
            mapper.deleteObjectRecord(id);
        }
        mapper.markCleaned();
    }
}
