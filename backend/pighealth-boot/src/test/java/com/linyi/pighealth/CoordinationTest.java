package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties="jdocindex.directory=target/coordination-test-index")
@Transactional
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="PIGHEALTH_DB_TEST",matches="true")
class CoordinationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    FarmAccessTest client() {
        var c = new FarmAccessTest();
        c.mvc=mvc;
        c.db=db;
        c.json=json;
        return c;
    }

    @Test
    void platformLogoutRetainsAccountAndOtherSessions() throws Exception {
        var c=client();
        c.setup();
        var old=c.sign("staff");
        String id=db.queryForObject("select id from account where login_norm=?",UUID.class,"staff"+c.suffix).toString();
        var url="/platform/accounts/"+id+"/sign-out-all";
        var reason=Map.of("reason","test");
        c.send("POST",url,reason,403);
        c.sign("admin");
        c.send("POST",url,Map.of("reason"," "),422);
        c.post(url,reason);
        c.send("GET","/me",null,200);
        c.token=old;
        c.send("GET","/me",null,401);
        c.sign("staff");
    }

    @Test
    void platformDecisionAndPersonalReceiptAfterFreeze() throws Exception {
        var c=client();
        var f=c.fieldSetup();
        String url="/me/farm-changes/"+f.farm()+"/freeze";
        var reason=Map.of("reason","test");
        c.token=f.worker();
        c.send("POST",url,reason,404);
        c.token=f.owner();
        String req=c.post(url,reason).asText();
        c.send("POST",url,reason,409);
        c.token=f.worker();
        assertThat(c.send("GET","/me/farm-changes",null,200)).isEmpty();
        c.sign("admin");
        var row=c.send("GET","/platform/farm-changes",null,200).get(0);
        c.version=row.get("farmVersion").asInt();
        c.post("/platform/farm-changes/"+req+"/approve",reason);
        c.send("POST","/platform/farm-changes/"+req+"/approve",reason,409);
        assertThat(db.queryForObject("""
                select count(*) from work_item w join notification n on n.work_id=w.id
                join farm_change_request r on r.id=w.source_id
                where w.kind='FARM_CHANGE' and w.space='PERSONAL' and w.status='DONE'
                and n.recipient=r.requester and w.source_id=?::uuid
                """,Integer.class,req)).isEqualTo(1);
        c.sign("owner");
        assertThat(c.send("GET","/me/farm-changes",null,200).get(0).path("status").asText()).isEqualTo("APPROVED");
        assertThat(c.send("GET","/me/managed-farms",null,200).get(0).path("status").asText()).isEqualTo("FROZEN");
        c.post("/me/farm-changes/"+f.farm()+"/restore",reason);
    }

    @Test
    void receiptIsPersonalAndFilteredByCurrentFarm() throws Exception {
        var c=client();
        c.setup();
        c.sign("admin");
        var first=c.register("FA");
        var second=c.register("FB");
        c.sign("owner");
        c.accept(first);
        c.accept(second);
        String one=first.path("id").asText();
        String two=second.path("id").asText();
        c.select(one);
        var reason=Map.of("reason","test");
        String req=c.post("/me/farm-changes/"+one+"/freeze",reason).asText();
        c.send("POST","/me/farm-changes/"+two+"/freeze",reason,404);
        c.select(two);
        assertThat(c.send("GET","/me/farm-changes",null,200)).isEmpty();
        c.sign("admin");
        c.version=c.send("GET","/platform/farm-changes",null,200).get(0).path("farmVersion").asInt();
        c.post("/platform/farm-changes/"+req+"/decline",reason);
        c.sign("owner");
        assertThat(c.send("GET","/me/farm-changes",null,200).get(0).path("status").asText()).isEqualTo("DECLINED");
        assertThat(c.send("GET","/me/notifications",null,200).toString()).contains(req);
    }

    @Test
    void privilegedAccountRequiresIndependentReauthorization() throws Exception {
        var c=client();
        c.setup();
        c.sign("admin");
        var reason=Map.of("reason","test");
        var admin=db.queryForObject("select id from account where login_norm=?",UUID.class,"admin"+c.suffix);
        c.send("POST","/platform/accounts/"+admin+"/challenge",reason,404);
        var staff=db.queryForObject("select id from account where login_norm=?",UUID.class,"staff"+c.suffix);
        String grant=c.post("/platform/admin-grants", Map.of("targetAccountId",staff,"reason","test")).asText();
        String path="/platform/accounts/"+staff+"/challenge";
        c.send("POST",path,reason,404);
        c.version=2;
        c.post("/platform/admin-grants/"+grant+"/revoke",reason);
        var challenge=c.post(path,reason).get("challenge").asText();
        c.send("POST","/auth/password-resets",
                Map.of("challenge",challenge,"newPassword",UUID.randomUUID().toString()),204);
        assertThat(db.queryForObject("select admin from account where id=?",Boolean.class,staff)).isFalse();
    }

    @Test
    void receiverMustAcceptBeforeOwnerChanges() throws Exception {
        var c=client();
        var f=c.fieldSetup();
        var input=Map.of("penId",f.pen(),"memberId",f.workerId(),"role","WORKER",
                "priority","NORMAL","title","test","dueAt",java.time.OffsetDateTime.now().plusHours(2).toString());
        var item=c.post(f.path()+"/work-items",input).asText();
        var path=f.path()+"/work-items/"+item;
        var impact=f.path()+"/members/"+f.workerId()+"/impact";
        assertThat(c.send("GET",impact,null,200).toString()).contains(item);
        db.update("insert into role_grant(farm_id,membership_id,role,pen_id,granted_by) select farm_id,id,'WORKER',?::uuid,account_id from membership where id=?::uuid",f.pen(),f.vetId());
        var body=Map.of("memberId",f.vetId(),"reason","shift");
        var req=c.post(path+"/offer",body).asText();
        String decision=f.path()+"/work-transfers/"+req;
        c.token=f.worker();
        c.send("GET",impact,null,403);
        c.send("POST",decision+"/accept",Map.of(),409);
        c.send("GET",path,null,200);
        c.token=f.vet();
        assertThat(c.send("GET",f.path()+"/work-transfers",null,200).toString()).contains(req);
        c.post(decision+"/decline",Map.of());
        c.token=f.owner();
        var next=c.post(path+"/offer",body).asText();
        c.token=f.vet();
        c.post(f.path()+"/work-transfers/"+next+"/accept",Map.of());
        assertThat(c.send("GET",path+"/steps",null,200).size()).isGreaterThanOrEqualTo(2);
        c.token=f.worker();
        c.send("GET",path+"/steps",null,404);
    }

    @Test
    void liveTransfersRejectDuplicatesButExpiredOrOutdatedOffersCanBeReplaced() throws Exception {
        var c = client();
        var f = c.fieldSetup();
        db.update("""
                insert into role_grant(farm_id,membership_id,role,pen_id,granted_by)
                select farm_id,id,'WORKER',?::uuid,account_id from membership where id=?::uuid
                """, f.pen(), f.vetId());
        String item = c.post(f.path() + "/work-items", Map.of("penId", f.pen(), "memberId", f.workerId(),
                "role", "WORKER", "priority", "NORMAL", "title", "shift",
                "dueAt", java.time.OffsetDateTime.now().plusHours(2).toString())).asText();
        String offer = f.path() + "/work-items/" + item + "/offer";
        String responses = f.path() + "/work-transfers/";
        var body = Map.of("memberId", f.vetId(), "reason", "shift");
        String first = c.post(offer, body).asText();
        assertThat(c.send("POST", offer, body, 409).path("code").asText()).isEqualTo("TRANSFER_UNAVAILABLE");
        c.version = 2;
        c.send("POST", offer, body, 412);
        c.version = 1;
        db.update("update work_transfer set expires_at=clock_timestamp() where id=?::uuid", first);
        c.token = f.vet();
        c.send("POST", responses + first + "/accept", Map.of(), 409);
        c.token = f.owner();
        String second = c.post(offer, body).asText();
        db.update("update work_item set row_version=row_version+1 where id=?::uuid", item);
        c.version = 2;
        String latest = c.post(offer, body).asText();
        assertThat(db.queryForList("select id::text from work_transfer where work_id=?::uuid and status='EXPIRED'",
                String.class, item)).containsExactlyInAnyOrder(first, second);
        String cancel = responses + latest + "/cancel";
        c.token = f.vet();
        c.send("POST", cancel, Map.of(), 403);
        c.token = f.owner();
        c.key = UUID.randomUUID().toString();
        assertThat(c.post(cancel, Map.of()).asText()).isEqualTo(latest);
        assertThat(c.post(cancel, Map.of()).asText()).isEqualTo(latest);
        c.key = null;
        c.token = f.vet();
        assertThat(c.send("POST", responses + latest + "/accept", Map.of(), 409).path("code").asText())
                .isEqualTo("TRANSFER_UNAVAILABLE");
        assertThat(db.queryForObject("select count(*) from work_transfer where work_id=?::uuid and status='OPEN'",
                Integer.class, item)).isZero();
    }

    @Test
    void followUpAndNudgeDoNotChangeWorkOrDuplicateMessages() throws Exception {
        var c=client();
        var f=c.fieldSetup();
        c.token=f.worker();
        var incident=c.send("POST",f.path()+"/incidents",f.report(),201).get("id").asText();
        c.token=f.owner();
        var ip=f.path()+"/incidents/"+incident;
        c.post(ip+"/assign",Map.of("memberId",f.vetId(),"reason","test"));
        for (var kind:List.of("INCIDENT","CASE")) {
            var row=db.queryForMap("select id,row_version from work_item where farm_id=?::uuid and kind=?",f.farm(),kind);
            String path=f.path()+"/work-items/"+row.get("id")+(kind.equals("CASE")?"/follow-up":"/nudge");
            c.version=((Number)row.get("row_version")).intValue();
            c.token=f.worker();
            c.send("POST",path,Map.of("reason","test"),403);
            c.token=f.owner();
            c.post(path,Map.of("reason","test"));
            c.send("POST",path,Map.of("reason","test"),409);
            assertThat(db.queryForMap("select id,row_version from work_item where id=?",row.get("id"))).isEqualTo(row);
            if(kind.equals("INCIDENT")){
                c.token=f.vet();
                c.version=2;
                c.post(ip+"/claim",Map.of());
                c.version++;
                c.post(ip+"/open-case",Map.of("reason","test"));
            }
        }
    }
}
