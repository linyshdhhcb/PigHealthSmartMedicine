package com.linyi.pighealth.farm;

import com.linyi.pighealth.system.ApiError;

import io.minio.*;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.*;
import java.util.UUID;

@Service
public class ReportFiles {
    private final MinioClient client;
    private final String bucket;
    private final JdbcTemplate db;

    ReportFiles(
            JdbcTemplate db,
            @Value("${MINIO_ENDPOINT:http://127.0.0.1:19000}") String url,
            @Value("${MINIO_USER:pighealth}") String user,
            @Value("${MINIO_PASSWORD:}") String password,
            @Value("${MINIO_BUCKET:muzhi-health}") String bucket) {
        this.db = db;
        this.bucket = bucket;
        client =
                password.isBlank()
                        ? null
                        : MinioClient.builder().endpoint(url).credentials(user, password).build();
    }

    void put(UUID id, byte[] bytes) {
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
            org.springframework.transaction.support.TransactionSynchronizationManager
                    .registerSynchronization(
                            new org.springframework.transaction.support
                                    .TransactionSynchronization() {
                                @Override
                                public void afterCompletion(int status) {
                                    if (status == STATUS_ROLLED_BACK)
                                        try {
                                            client.removeObject(
                                                    RemoveObjectArgs.builder()
                                                            .bucket(bucket)
                                                            .object("exports/" + id)
                                                            .build());
                                        } catch (Exception ignored) {
                                            /* Expired jobs are collected by cleanup. */
                                        }
                                }
                            });
        } catch (Exception e) {
            throw new ApiError(503, "EXPORT_STORAGE_UNAVAILABLE");
        }
    }

    byte[] read(UUID id) {
        try (var stream =
                client.getObject(
                        GetObjectArgs.builder().bucket(bucket).object("exports/" + id).build())) {
            return stream.readAllBytes();
        } catch (Exception e) {
            throw new ApiError(503, "EXPORT_STORAGE_UNAVAILABLE");
        }
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 30000)
    public void cleanup() {
        db.update(
"""
update report_export x set state=case when expires_at<=clock_timestamp() then 'EXPIRED' else 'CANCELLED' end
where state in ('PENDING','READY') and (expires_at<=clock_timestamp() or
(permission_id is not null and not exists(select from report_permission p join role_grant g on g.id=p.grant_id
where p.id=x.permission_id and p.revoked_at is null and g.revoked_at is null and (g.valid_to is null or g.valid_to>clock_timestamp()))))
""");
        db.update(
                "update report_export set filters='{}' where state in ('EXPIRED','CANCELLED') and"
                    + " filters<>'{}'::jsonb");
        if (client == null) return;
        for (UUID id :
                db.queryForList(
                        "select id from report_export where state in ('EXPIRED','CANCELLED') and"
                                + " cleaned_at is null order by expires_at limit 100",
                        UUID.class)) {
            try {
                client.removeObject(
                        RemoveObjectArgs.builder().bucket(bucket).object("exports/" + id).build());
            } catch (Exception e) {
                continue;
            }
            db.update("update report_export set cleaned_at=clock_timestamp() where id=?", id);
        }
    }
}
