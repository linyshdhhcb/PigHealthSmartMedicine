package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import com.fasterxml.jackson.databind.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import com.sun.net.httpserver.HttpServer;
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
import com.linyi.pighealth.system.worker.ReminderWorker;

@SpringBootTest(properties={"jdocindex.directory=target/reminder-channel-test-index","pighealth.reminder.interval-ms=86400000","pighealth.reminder.initial-delay-ms=86400000"})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="PIGHEALTH_DB_TEST",matches="true")
class ReminderChannelsTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @Autowired ReminderWorker worker;
    static ServerSocket smtp;
    static HttpServer http;
    static volatile int smtpCode=450, gatewayCode=503;
    static volatile boolean loseAck=false;
    static List<String> accepted = new CopyOnWriteArrayList<>(), rcpts = new CopyOnWriteArrayList<>();
    static List<String> keys = new CopyOnWriteArrayList<>(), signatures = new CopyOnWriteArrayList<>(), bodies = new CopyOnWriteArrayList<>();
    static final String KEY="qa-local-gateway-key";

    @DynamicPropertySource static void services(DynamicPropertyRegistry r) throws Exception {
        smtp=new ServerSocket(0,8,InetAddress.getLoopbackAddress());
        Thread.ofPlatform().daemon().start(()->{
            while(!smtp.isClosed()) try(Socket client=smtp.accept()){ serve(client); } catch(IOException ignored){}
        });
        http=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        http.createContext("/pending", e->{
            keys.add(e.getRequestHeaders().getFirst("Idempotency-Key"));
            signatures.add(e.getRequestHeaders().getFirst("X-PigHealth-Signature"));
            bodies.add(new String(e.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            if(!("Bearer "+KEY).equals(e.getRequestHeaders().getFirst("Authorization"))) e.sendResponseHeaders(401,-1);
            else e.sendResponseHeaders(gatewayCode,-1);
            e.close();
        }); http.start();
        r.add("PIGHEALTH_REMINDER_URL",()->"http://127.0.0.1:"+http.getAddress().getPort()+"/pending");
        r.add("PIGHEALTH_REMINDER_KEY",()->KEY);
        r.add("pighealth.reminder.email-enabled",()->true);
        r.add("pighealth.email.smtp-host",()->"127.0.0.1");
        r.add("pighealth.email.smtp-port",smtp::getLocalPort);
        r.add("pighealth.email.smtp-from",()->"notify@example.test");
        r.add("pighealth.email.smtp-starttls",()->false);
    }
    static void serve(Socket client) throws IOException {
        client.setSoTimeout(6000);
        var reader=new BufferedReader(new InputStreamReader(client.getInputStream(),StandardCharsets.UTF_8));
        var writer=new BufferedWriter(new OutputStreamWriter(client.getOutputStream(),StandardCharsets.UTF_8));
        out(writer,"220 localhost sink");
        String line;
        while((line=reader.readLine())!=null) {
            if(line.startsWith("EHLO")||line.startsWith("HELO")) out(writer,"250 localhost");
            else if(line.startsWith("MAIL FROM")) out(writer,"250 OK");
            else if(line.startsWith("RCPT TO")) { rcpts.add(line); out(writer,smtpCode+" test recipient"); }
            else if(line.equals("DATA")) {
                out(writer,"354 continue"); StringBuilder payload=new StringBuilder();
                while((line=reader.readLine())!=null&&!line.equals(".")) payload.append(line).append('\n');
                accepted.add(payload.toString());
                if(loseAck) { try { Thread.sleep(5000); } catch(InterruptedException e){Thread.currentThread().interrupt();} return; }
                out(writer,"250 accepted");
            } else if(line.equals("QUIT")){ out(writer,"221 bye"); return; }
            else out(writer,"250 OK");
        }
    }
    static void out(BufferedWriter w,String s)throws IOException { w.write(s+"\r\n");w.flush(); }
    @AfterAll static void stop()throws IOException{if(smtp!=null)smtp.close();if(http!=null)http.stop(0);}

    JsonNode call(String method,String route,Object body,String token,int code) throws Exception {
        return call(method,route,body,token,code,UUID.randomUUID().toString());
    }
    JsonNode call(String method,String route,Object body,String token,int code,String key)throws Exception{
        var req=request(HttpMethod.valueOf(method),"/api/v1"+route).header("X-Context-Version","1")
            .header("Idempotency-Key",key).contentType("application/json");
        if(token!=null)req.header("Authorization","Bearer "+token);
        if(body!=null)req.content(json.writeValueAsBytes(body));
        var res=mvc.perform(req).andReturn().getResponse();
        assertThat(res.getStatus()).as(route+" "+res.getContentAsString()).isEqualTo(code);
        return json.readTree(res.getContentAsByteArray());
    }
    record Person(UUID id,String token){}
    Person person(String prefix,boolean verify)throws Exception{
        String name=prefix+UUID.randomUUID().toString().substring(0,8), password=UUID.randomUUID().toString();
        var hash=new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder().encode(password);
        UUID id=db.queryForObject("insert into account(login_norm,password_hash) values(?,?) returning id",UUID.class,name,hash);
        if(verify)db.update("insert into user_profile(account_id,email,email_verified_at) values(?,?,now())",id,name+"@example.test");
        String token=call("POST","/auth/sessions",Map.of("login",name,"password",password,"deviceKey","qa-notice"),null,201).path("accessToken").asText();
        return new Person(id,token);
    }
    UUID note(UUID id){
        UUID work=db.queryForObject("insert into work_item(space,kind,title,assignee,due_at) values('PERSONAL','HANDOVER','PRIVATE QA TITLE',?,now()+interval '1 day') returning id",UUID.class,id);
        return db.queryForObject("select id from notification where work_id=? and recipient=? and event='ASSIGNED' and round_no=1",UUID.class,work,id);
    }
    String state(UUID note,String channel){
        return db.queryForObject("select d.state from reminder_delivery d join reminder_subscription s on s.id=d.subscription_id where d.notification_id=? and s.channel=?",String.class,note,channel);
    }
    String error(UUID note,String channel){
        return db.queryForObject("select d.last_error from reminder_delivery d join reminder_subscription s on s.id=d.subscription_id where d.notification_id=? and s.channel=?",String.class,note,channel);
    }
    UUID delivery(UUID note,String channel){
        return db.queryForObject("select d.id from reminder_delivery d join reminder_subscription s on s.id=d.subscription_id where d.notification_id=? and s.channel=?",UUID.class,note,channel);
    }
    void drain(){for(int i=0;i<10 && worker.deliver();i++){}}
    @Test void disabledMailNeverSends(){
        var disabled=new com.linyi.pighealth.system.integration.ReminderEmailGateway(false,"127.0.0.1",smtp.getLocalPort(),"","","notify@example.test",false,false);
        assertThat(disabled.configured()).isFalse();
        assertThat(disabled.send(UUID.randomUUID(),"unused@example.test")).isEqualTo("UNCONFIGURED");
    }
    @Test void channelsConsentDeliveryAndUnknownSafety()throws Exception{
        Person a=person("ntf",true), b=person("ntf",false);
        String api="/me/reminders";
        call("POST",api,Map.of("channel","EMAIL"),b.token(),409);
        UUID prior=note(a.id());
        String key=UUID.randomUUID().toString();
        var eg=call("POST",api,Map.of("channel","EMAIL"),a.token(),200,key);
        assertThat(call("POST",api,Map.of("channel","EMAIL"),a.token(),200,key)).isEqualTo(eg);
        String mailSub=eg.asText();
        String gateSub=call("POST",api,Map.of(),a.token(),200).asText();
        assertThat(db.queryForObject("select count(*) from reminder_delivery where notification_id=?",Integer.class,prior)).isZero();
        UUID n=note(a.id());
        assertThat(db.queryForObject("select count(*) from reminder_delivery where notification_id=?",Integer.class,n)).isEqualTo(2);
        drain(); assertThat(state(n,"EMAIL")).isEqualTo("WAITING"); assertThat(error(n,"EMAIL")).isEqualTo("TEMPORARY");
        assertThat(state(n,"GATEWAY")).isEqualTo("WAITING"); assertThat(accepted).isEmpty();
        assertThat(keys).hasSize(1); assertThat(json.readTree(bodies.getFirst()).size()).isEqualTo(2);
        var mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(KEY.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        assertThat(signatures.getFirst()).isEqualTo("sha256="+HexFormat.of().formatHex(mac.doFinal((keys.getFirst()+"\n"+bodies.getFirst()).getBytes(StandardCharsets.UTF_8))));
        smtpCode=250;gatewayCode=202;
        db.update("update reminder_delivery set next_at=now() where notification_id=?",n);drain();
        assertThat(state(n,"EMAIL")).isEqualTo("SENT");assertThat(state(n,"GATEWAY")).isEqualTo("SENT");
        assertThat(keys).hasSize(2).containsOnly(keys.getFirst());
        assertThat(accepted).hasSize(1);assertThat(accepted.getFirst()).doesNotContain("PRIVATE QA TITLE",a.id().toString());
        call("POST",api+"/"+gateSub+"/stop",Map.of(),b.token(),404);
        call("POST",api+"/"+gateSub+"/stop",Map.of(),a.token(),200);
        smtpCode=550; UUID rejected=note(a.id());drain();
        assertThat(state(rejected,"EMAIL")).isEqualTo("FAILED");
        assertThat(error(rejected,"EMAIL")).isEqualTo("REJECTED");
        String safeRetry=api+"/deliveries/"+delivery(rejected,"EMAIL")+"/retry";
        call("POST",safeRetry,Map.of(),b.token(),404);
        smtpCode=250;
        call("POST",safeRetry,Map.of(),a.token(),200);drain();
        assertThat(state(rejected,"EMAIL")).isEqualTo("SENT");
        assertThat(accepted).hasSize(2);
        loseAck=true; UUID u=note(a.id());drain();
        assertThat(state(u,"EMAIL")).isEqualTo("FAILED");assertThat(error(u,"EMAIL")).isEqualTo("UNKNOWN");
        assertThat(accepted).hasSize(3);drain();assertThat(accepted).hasSize(3);
        String retry=api+"/deliveries/"+delivery(u,"EMAIL")+"/retry";
        call("POST",retry,Map.of(),a.token(),404);call("POST",retry,Map.of(),b.token(),404);
        var status=call("GET",api,null,a.token(),200);
        assertThat(status.at("/channels/1/items/0/retryable").asBoolean()).isFalse();
        assertThat(status.toString()).doesNotContain("PRIVATE QA TITLE","@example.test");
        // Expired SMTP lease is ambiguous; never re-send.
        UUID lease=note(a.id());
        db.update("update reminder_delivery set state='SENDING',lease_until=now()-interval '1 minute',attempt=1 where notification_id=?",lease);
        drain();assertThat(error(lease,"EMAIL")).isEqualTo("UNKNOWN");assertThat(accepted).hasSize(3);
        UUID pending=note(a.id());
        db.update("update user_profile set email=?,email_verified_at=now() where account_id=?",a.id()+"@example.test",a.id());
        assertThat(state(pending,"EMAIL")).isEqualTo("CANCELLED");
        assertThat(db.queryForObject("select revoked_at is not null from reminder_subscription where id=?::uuid",Boolean.class,mailSub)).isTrue();
        UUID later=note(a.id());assertThat(db.queryForObject("select count(*) from reminder_delivery where notification_id=?",Integer.class,later)).isZero();
        call("GET",api,null,b.token(),200);
    }
}
