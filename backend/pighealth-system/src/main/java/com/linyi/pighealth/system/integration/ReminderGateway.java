package com.linyi.pighealth.system.integration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@Component
public class ReminderGateway {
    private final URI endpoint;
    private final String key;
    private final HttpClient client =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(3))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

    public ReminderGateway(
            @Value("${PIGHEALTH_REMINDER_URL:}") String url,
            @Value("${PIGHEALTH_REMINDER_KEY:}") String key) {
        this.key = key;
        URI target = null;
        try {
            var u = URI.create(url);
            if (u.getHost() != null
                    && u.getUserInfo() == null
                    && u.getFragment() == null
                    && u.getQuery() == null
                    && ("https".equalsIgnoreCase(u.getScheme())
                            || ("http".equalsIgnoreCase(u.getScheme())
                                    && "127.0.0.1".equals(u.getHost())))) target = u;
        } catch (IllegalArgumentException ignored) {
        }
        endpoint = target;
    }

    public boolean configured() {
        return endpoint != null && !key.isBlank();
    }

    public String send(UUID delivery, UUID recipient) {
        if (!configured()) return "UNCONFIGURED";
        try {
            String body = "{\"recipient\":\"" + recipient + "\",\"template\":\"INBOX_PENDING\"}";
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String signature = HexFormat.of().formatHex(mac.doFinal(
                    (delivery + "\n" + body).getBytes(StandardCharsets.UTF_8)));
            var request =
                    HttpRequest.newBuilder(endpoint)
                            .timeout(Duration.ofSeconds(6))
                            .header("Authorization", "Bearer " + key)
                            .header("Idempotency-Key", delivery.toString())
                            .header("Content-Type", "application/json")
                            .header("X-PigHealth-Signature", "sha256=" + signature)
                            .POST(HttpRequest.BodyPublishers.ofString(body))
                            .build();
            int code = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (code >= 200 && code < 300) return null;
            return code == 429 || code == 408 || code >= 500 ? "TEMPORARY" : "REJECTED";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "INTERRUPTED";
        } catch (Exception e) {
            return "NETWORK";
        }
    }
}
