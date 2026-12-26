package com.linyi.pighealth.system.integration;

import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Component
public class WechatGateway {
    public record Subject(String appId, String digest) {}

    private final String appId, secret;
    private final ObjectMapper json;
    private final HttpClient client =
            HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(4))
                    .followRedirects(HttpClient.Redirect.NEVER)
                    .build();

    public WechatGateway(
            @Value("${PIGHEALTH_WECHAT_APP_ID:}") String appId,
            @Value("${PIGHEALTH_WECHAT_SECRET:}") String secret,
            ObjectMapper json) {
        this.appId = appId;
        this.secret = secret;
        this.json = json;
    }

    private String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    public Subject exchange(String code) {
        return recipient(code).subject();
    }

    public record Recipient(Subject subject,String openId) {
        @Override public String toString() { return "WechatRecipient[redacted]"; }
    }

    public Recipient recipient(String code) {
        ApiError.require(!appId.isBlank() && !secret.isBlank(), 503, "WECHAT_NOT_CONFIGURED");
        String credential = ApiError.field(code, 256);
        try {
            var url =
                    URI.create(
                            "https://api.weixin.qq.com/sns/jscode2session?appid="
                                    + encode(appId)
                                    + "&secret="
                                    + encode(secret)
                                    + "&js_code="
                                    + encode(credential)
                                    + "&grant_type=authorization_code");
            var reply =
                    client.send(
                            HttpRequest.newBuilder(url)
                                    .timeout(Duration.ofSeconds(8))
                                    .GET()
                                    .build(),
                            HttpResponse.BodyHandlers.ofByteArray());
            ApiError.require(
                    reply.statusCode() == 200 && reply.body().length < 16384,
                    503,
                    "WECHAT_UNAVAILABLE");
            var data = json.readTree(reply.body());
            int error = data.path("errcode").asInt(0);
            if (error == 40029 || error == 40163) throw new ApiError(401, "WECHAT_CODE_INVALID");
            ApiError.require(
                    error == 0
                            && data.path("openid").isTextual()
                            && !data.path("openid").asText().isBlank(),
                    503,
                    "WECHAT_UNAVAILABLE");
            String openId = data.get("openid").asText();
            return new Recipient(new Subject(appId, Access.digest(appId + "\n" + openId)), openId);
        } catch (ApiError e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiError(503, "WECHAT_UNAVAILABLE");
        } catch (Exception ignored) {
            throw new ApiError(503, "WECHAT_UNAVAILABLE");
        }
    }
}
