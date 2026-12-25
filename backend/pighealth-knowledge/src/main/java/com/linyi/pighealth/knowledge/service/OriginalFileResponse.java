package com.linyi.pighealth.knowledge.service;

import com.linyi.pighealth.knowledge.storage.KnowledgeFormats;
import com.linyi.pighealth.system.exception.ApiError;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** HTTP representation only; caller must authorize and verify original bytes first. */
public final class OriginalFileResponse {
    private OriginalFileResponse() {}

    /** JSON preview representation; Jackson encodes byte[] losslessly as Base64. */
    public record Preview(String contentType, String sha256, byte[] data) {}

    public static ResponseEntity<?> build(UUID id, String extension, String digest, byte[] bytes, boolean preview, String encoding) {
        var response = ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox; default-src 'none'");
        if (preview) {
            // Raw file responses can be treated as downloads by browser clients,
            // including when their Content-Disposition is inline. The preview
            // is an ordinary authenticated JSON representation, not navigation.
            var format = KnowledgeFormats.format(extension);
            String type = format.contentType();
            if ("base64".equals(encoding))
                return response.contentType(MediaType.APPLICATION_JSON).body(new Preview(type, digest, bytes));
            if (!"binary".equals(encoding)) throw new ApiError(400, "UNSUPPORTED_PREVIEW_ENCODING");
            // Raw preview is always inert for formats capable of active browser execution.
            String rawType = "pdf".equals(format.previewMode()) ? type
                    : java.util.Set.of("text", "markdown", "csv", "rtf").contains(format.previewMode()) ? "text/plain"
                    : "application/octet-stream";
            return response.contentType(MediaType.parseMediaType(rawType)).body(bytes);
        }
        return response.contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(id + "." + extension).build().toString())
                .body(bytes);
    }
}
