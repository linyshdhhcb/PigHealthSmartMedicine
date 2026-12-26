package com.linyi.pighealth.system.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class WechatSender {
    private final String app, secret, template, field;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final ObjectMapper json;
    private String token;
    private long refreshAt;

    public WechatSender(@Value("${PIGHEALTH_WECHAT_APP_ID:}") String app,
            @Value("${PIGHEALTH_WECHAT_SECRET:}") String secret,
            @Value("${PIGHEALTH_WECHAT_TODO_TEMPLATE:}") String template,
            @Value("${PIGHEALTH_WECHAT_TODO_FIELD:}") String field, ObjectMapper json) {
        this.app=app; this.secret=secret; this.template=template; this.field=field; this.json=json;
    }

    public String app() { return app; }
    public String template() { return template; }
    public boolean enabled() {
        return !app.isBlank() && !secret.isBlank() && template.matches("[A-Za-z0-9_-]{1,128}") && field.matches("thing[0-9]{1,3}");
    }

    protected com.fasterxml.jackson.databind.JsonNode post(String path, Object body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("https://api.weixin.qq.com/cgi-bin/"+path))
                .timeout(Duration.ofSeconds(6)).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(body))).build();
        var response=client.send(request,HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode()!=200 || response.body().length>16384) throw new java.io.IOException();
        return json.readTree(response.body());
    }

    private synchronized String token() throws Exception {
        if (token!=null && System.currentTimeMillis()<refreshAt) return token;
        var reply=post("stable_token",Map.of("grant_type","client_credential","appid",app,"secret",secret));
        String value=reply.path("access_token").asText("");
        if (!value.matches("[A-Za-z0-9_-]{8,1024}")) throw new java.io.IOException();
        refreshAt=System.currentTimeMillis()+Math.max(0, Math.min(7200,reply.path("expires_in").asInt())-120)*1000L;
        return token=value;
    }

    public String send(String recipient) {
        if (!enabled()) return "REJECTED";
        try {
            var body=Map.of("touser",recipient,"template_id",template,"page","pages/index/index?entry=todo",
                    "data",Map.of(field,Map.of("value","您有新的待办，请登录查看")));
            var result=post("message/subscribe/send?access_token="+token(),body).path("errcode");
            if (!result.isIntegralNumber() || !result.canConvertToInt()) return "UNKNOWN";
            return result.intValue()==0 ? "ACCEPTED" : "REJECTED";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) { /* never log gateway responses or request URLs */ }
        return "UNKNOWN";
    }
}
