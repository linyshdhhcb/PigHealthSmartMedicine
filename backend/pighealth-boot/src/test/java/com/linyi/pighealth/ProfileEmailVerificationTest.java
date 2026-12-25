package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import com.fasterxml.jackson.databind.*;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "jdocindex.directory=target/profile-email-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class ProfileEmailVerificationTest {
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    com.linyi.pighealth.system.integration.WechatGateway wechat;
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    static final BlockingQueue<String> codes = new LinkedBlockingQueue<>();
    static ServerSocket smtp;
    static volatile boolean reject;

    @DynamicPropertySource
    static void mail(DynamicPropertyRegistry r) throws IOException {
        smtp = new ServerSocket(0, 8, InetAddress.getLoopbackAddress());
        Thread.ofPlatform().daemon().start(() -> {
            while (!smtp.isClosed()) {
                try (Socket client = smtp.accept()) { serve(client); }
                catch (IOException ignored) {}
            }
        });
        r.add("pighealth.email.verification-enabled", () -> true);
        r.add("pighealth.email.verification-secret", () -> "test-only-secret-" + UUID.randomUUID());
        r.add("pighealth.email.smtp-host", () -> "127.0.0.1");
        r.add("pighealth.email.smtp-port", smtp::getLocalPort);
        r.add("pighealth.email.smtp-from", () -> "verify@example.test");
        r.add("pighealth.email.smtp-starttls", () -> false);
    }

    static void serve(Socket client) throws IOException {
        client.setSoTimeout(7000);
        try (var reader = new BufferedReader(new InputStreamReader(client.getInputStream(),StandardCharsets.UTF_8));
             var writer = new BufferedWriter(new OutputStreamWriter(client.getOutputStream(),StandardCharsets.UTF_8))) {
            respond(writer,"220 localhost test smtp");
            String line;
            while ((line=reader.readLine()) != null) {
                if (line.startsWith("EHLO") || line.startsWith("HELO")) respond(writer,"250 localhost");
                else if (line.startsWith("MAIL FROM")) respond(writer,"250 OK");
                else if (line.startsWith("RCPT TO")) respond(writer,reject ? "550 rejected" : "250 OK");
                else if (line.equals("DATA")) {
                    respond(writer,"354 go ahead");
                    StringBuilder payload = new StringBuilder();
                    while ((line=reader.readLine()) != null && !line.equals(".")) payload.append(line).append("\r\n");
                    try {
                        var message = new MimeMessage(Session.getInstance(new Properties()),
                                new ByteArrayInputStream(payload.toString().getBytes(StandardCharsets.UTF_8)));
                        var matcher = Pattern.compile("(?<![0-9])[0-9]{6}(?![0-9])").matcher(message.getContent().toString());
                        if (matcher.find()) codes.add(matcher.group());
                    } catch (Exception ignored) {}
                    respond(writer,"250 stored");
                } else if (line.equals("QUIT")) { respond(writer,"221 bye"); return; }
                else respond(writer,"250 OK");
            }
        }
    }
    static void respond(BufferedWriter w,String line) throws IOException { w.write(line+"\r\n");w.flush(); }
    @AfterAll static void close() throws IOException { if (smtp != null) smtp.close(); }

    JsonNode call(String method,String path,Object body,String token,int status) throws Exception {
        var req = request(HttpMethod.valueOf(method),"/api/v1"+path)
                .header("X-Context-Version","1").header("If-Match","\"1\"")
                .header("Idempotency-Key", UUID.randomUUID()).contentType("application/json");
        if (token != null) req.header("Authorization","Bearer "+token);
        if (body != null) req.content(json.writeValueAsBytes(body));
        var response = mvc.perform(req).andReturn().getResponse();
        assertThat(response.getStatus()).as(path).isEqualTo(status);
        return json.readTree(response.getContentAsByteArray());
    }
    String newUser(String login,String password) {
        String hash=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(password);
        db.update("insert into account(login_norm,password_hash) values(?,?)",login,hash);
        return db.queryForObject("select id::text from account where login_norm=?",String.class,login);
    }
    String login(String login,String pass) throws Exception {
        return call("POST","/auth/sessions",Map.of("login",login,"password",pass,"deviceKey","email-test"),null,201).path("accessToken").asText();
    }

    @Test
    void deliveredCodeIsBoundLimitedExpiringAndSingleUse() throws Exception {
        codes.clear();reject=false;
        String suffix=UUID.randomUUID().toString().substring(0,8), pass=UUID.randomUUID().toString();
        String first="maila"+suffix, other="mailb"+suffix;
        String id=newUser(first,pass);
        String secondId=newUser(other,pass);
        String ticket=UUID.randomUUID().toString();
        org.mockito.Mockito.when(wechat.exchange(ticket)).thenReturn(
                new com.linyi.pighealth.system.integration.WechatGateway.Subject("qa-profile",UUID.randomUUID().toString()));
        String a=call("POST","/auth/wechat-sessions",Map.of("code",ticket,"bind",true,"login",first,"password",pass),null,201)
                .path("accessToken").asText();
        String b=login(other,pass), otherSession=login(first,pass);
        assertThat(db.queryForObject("select channel from device_session where token_digest=?",String.class,
                com.linyi.pighealth.system.security.Access.digest(a))).isEqualTo("MINIAPP");
        String path="/me/profile/email";
        String target="recipient-"+suffix+"@example.test";
        call("GET","/me/profile",null,null,401);
        call("PUT","/me/profile",Map.of("displayName","x","realName","","phone","","bio","","email",target),a,409);
        var profile=call("PUT","/me/profile",Map.of("displayName","QA mobile profile","realName","","phone","","bio",""),a,200);
        assertThat(profile.path("rowVersion").asLong()).isEqualTo(2);
        assertThat(profile.path("displayName").asText()).isEqualTo("QA mobile profile");
        assertThat(call("GET","/me/profile",null,b,200).path("displayName").asText()).isEmpty();
        var out=new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(64,48,java.awt.image.BufferedImage.TYPE_INT_RGB),"PNG",out);
        var avatar=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/me/profile/avatar")
                .file(new org.springframework.mock.web.MockMultipartFile("file","avatar.png","image/png",out.toByteArray()))
                .header("Authorization","Bearer "+a).header("X-Context-Version","1").header("If-Match","\"2\"")).andReturn().getResponse();
        assertThat(avatar.getStatus()).isEqualTo(200);
        assertThat(json.readTree(avatar.getContentAsByteArray()).path("avatarData").asText()).startsWith("data:image/png;base64,");
        assertThat(call("GET","/me/profile",null,b,200).path("avatarData").isNull()).isTrue();
        var clear=mvc.perform(request(HttpMethod.DELETE,"/api/v1/me/profile/avatar")
                .header("Authorization","Bearer "+a).header("X-Context-Version","1").header("If-Match","\"3\"")).andReturn().getResponse();
        assertThat(clear.getStatus()).isEqualTo(200);
        assertThat(json.readTree(clear.getContentAsByteArray()).path("avatarData").isNull()).isTrue();
        var delivery=call("POST",path+"/code",Map.of("email",target),a,200);
        assertThat(delivery.path("expiresInSeconds").asInt()).isEqualTo(300);
        String code=codes.poll(8,TimeUnit.SECONDS);
        assertThat(code).isNotNull();
        String stored=db.queryForObject("select code_digest from user_email_challenge where account_id=?::uuid",String.class,id);
        assertThat(stored).hasSize(64).isNotEqualTo(code);
        call("POST",path+"/code",Map.of("email",target),a,429);
        call("POST",path+"/code",Map.of("email",target),b,429);
        call("POST",path+"/verify",Map.of("email",target,"code",code),otherSession,422);
        call("POST",path+"/verify",Map.of("email","wrong-"+suffix+"@example.test","code",code),a,422);
        String wrong = code.equals("111111") ? "222222" : "111111";
        for(int i=0;i<2;i++) call("POST",path+"/verify",Map.of("email",target,"code",wrong),a,422);
        assertThat(db.queryForObject("select attempts from user_email_challenge where account_id=?::uuid",Integer.class,id)).isEqualTo(2);
        var verified=call("POST",path+"/verify",Map.of("email",target,"code",code),a,200);
        assertThat(verified.path("email").asText()).isEqualTo(target);
        assertThat(verified.path("emailVerifiedAt").isTextual()).isTrue();
        call("POST",path+"/verify",Map.of("email",target,"code",code),a,422);
        assertThat(call("GET","/me/profile",null,b,200).path("email").isNull()).isTrue();

        // Advance only isolated test fixture timestamps to exercise the real policies.
        db.update("update user_email_challenge set last_sent_at=now()-interval '61 seconds' where account_id=?::uuid",id);
        String second="next-"+suffix+"@example.test";
        call("POST",path+"/code",Map.of("email",second),a,200);
        String expiring=codes.poll(8,TimeUnit.SECONDS); assertThat(expiring).isNotNull();
        db.update("update user_email_challenge set expires_at=now()-interval '1 second',last_sent_at=now()-interval '61 seconds' where account_id=?::uuid",id);
        call("POST",path+"/verify",Map.of("email",second,"code",expiring),a,422);

        String third="third-"+suffix+"@example.test";
        call("POST",path+"/code",Map.of("email",third),a,200);
        code=codes.poll(8,TimeUnit.SECONDS);assertThat(code).isNotNull();
        wrong=code.equals("111111") ? "222222" : "111111";
        for(int i=0;i<5;i++) call("POST",path+"/verify",Map.of("email",third,"code",wrong),a,422);
        call("POST",path+"/verify",Map.of("email",third,"code",code),a,422);

        db.update("update user_email_challenge set last_sent_at=now()-interval '61 seconds' where account_id=?::uuid",id);
        reject=true;
        call("POST",path+"/code",Map.of("email","fail-"+suffix+"@example.test"),a,503);
        reject=false;
        assertThat(db.queryForObject("select code_digest is null from user_email_challenge where account_id=?::uuid",Boolean.class,id)).isTrue();
        call("POST",path+"/code",Map.of("email","fail-"+suffix+"@example.test"),a,429);
        assertThat(call("GET","/me/profile",null,a,200).path("email").asText()).isEqualTo(target);
    }
}
