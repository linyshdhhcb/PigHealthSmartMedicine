package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import com.fasterxml.jackson.databind.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties="jdocindex.directory=target/prescription-inventory-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="PIGHEALTH_DB_TEST",matches="true")
class PrescriptionInventoryTest {
    @Autowired MockMvc mvc; @Autowired JdbcTemplate db; @Autowired ObjectMapper json;
    private FarmAccessTest client(){var c=new FarmAccessTest();c.mvc=mvc;c.db=db;c.json=json;return c;}
    private String reviewer(FarmAccessTest c,FarmAccessTest.Field f)throws Exception{
        c.token=f.owner();c.epoch=2;
        db.update("insert into account(login_norm,password_hash,admin) select ?,password_hash,false from account where login_norm=?","stockpeer"+c.suffix,"staff"+c.suffix);
        var invite=c.post(f.path()+"/invitations",Map.of("targetIdentity","stockpeer"+c.suffix,"vetVerified",true,
            "bindings",List.of(Map.of("role","VET","houseId",f.house()))));
        String token=c.sign("stockpeer") ;c.accept(invite);c.select(f.farm());return token;
    }
    private String rx(FarmAccessTest c,FarmAccessTest.Field f,String peer,List<UUID> medicines)throws Exception{
        c.epoch=2;String incident=c.claim(f);c.post(incident+"/open-case",Map.of("reason","Synthetic QA case"));
        c.token=f.vet();var cases=c.send("GET",f.path()+"/casebook",null,200);
        String path=f.path()+"/cases/"+cases.get(0).path("id").asText();
        var detail=c.send("GET",path,null,200);c.version=detail.path("rowVersion").asInt();
        String confirmed=c.post(path+"/notes",Map.of("kind","CONFIRMATION","body","Synthetic accounting fixture only")).asText();
        c.version++;
        String id=c.post(path+"/prescriptions",Map.of("incidentId",detail.at("/sources/0/id").asText(),
            "confirmationId",confirmed,"locationVersion",detail.at("/sources/0/locationVersion").asLong(),"workerMemberId",f.workerId(),
            "basis","Synthetic QA","restrictions","Synthetic QA","validUntil",OffsetDateTime.now().plusHours(3).toString(),
            "lines",medicines.stream().map(m->Map.of("medicineRevisionId",m,"requirements","Synthetic data only; not clinical advice")).toList())).asText();
        String route=f.path()+"/prescriptions/"+id;
        if(peer==null){c.version=1;c.post(route+"/submit",Map.of());return route;}
        UUID peerMember=db.queryForObject("select m.id from membership m join account a on a.id=m.account_id where m.farm_id=?::uuid and a.login_norm=?",UUID.class,f.farm(),"stockpeer"+c.suffix);
        c.version=1;c.post(route+"/submit",Map.of("reviewerMemberId",peerMember));
        c.token=peer;c.version=2;c.post(route+"/approve",Map.of("reason","Synthetic independent QA"));return route;
    }
    private String lot(FarmAccessTest c,FarmAccessTest.Field f,UUID med,String label,String unit,String amount,LocalDate expiry)throws Exception{
        c.token=f.owner();c.epoch=2;var body=new HashMap<String,Object>(Map.of("medicineRevisionId",med,"lotNo",label,"unit",unit,"quantity",amount,"reason","Synthetic receipt"));
        if(expiry!=null)body.put("expiresOn",expiry);return c.post(f.path()+"/medicine-stock/lots",body).asText();
    }
    private Map<String,Object> allocation(UUID medicine,String lot,String unit,String qty,long version){
        return Map.of("medicineRevisionId",medicine,"stockLotId",lot,"unit",unit,"quantity",qty,"lotVersion",version);
    }
    private HashMap<String,Object> execution(List<Map<String,Object>> uses){
        var m=new HashMap<String,Object>(Map.of("reason","Synthetic actual execution accounting","occurredAt",OffsetDateTime.now().toString(),
            "targetChecked",true,"restrictionsChecked",true));if(uses!=null)m.put("consumptions",uses);return m;
    }
    private BigDecimal balance(String lot){return db.queryForObject("select balance from medicine_stock_lot where id=?::uuid",BigDecimal.class,lot);}
    private String id(String path){return path.substring(path.lastIndexOf('/')+1);}

    private UUID fixtureSource;
    private UUID fixtureBuild;

    // The concurrency test must commit its data. Do not leak its keyword-only
    // publication into later retrieval suites, except in explicit UI fixture mode.
    @AfterEach void unpublishOwnFixture() {
        if (fixtureSource == null || System.getenv("RX_STOCK_QA_SUFFIX") != null
                || System.getenv("RX_STOCK_QA_PASSWORD") != null) return;
        assertThat(db.queryForObject("select current_database()", String.class)).startsWith("muzhi_qa_");
        assertThat(db.update("delete from active_publication where source_id=? and build_id=?",
                fixtureSource, fixtureBuild)).isOne();
    }

    // Synthetic-only fixture satisfying the real catalog_origin view; no protected
    // literature or actual veterinary approval is fabricated or imported.
    private void evidence(UUID owner,UUID reviewer,UUID grant,UUID... medicines){
        UUID base=db.queryForObject("insert into knowledge_base(code,title,audience,created_by) values(?,?, 'ALL',?) returning id",UUID.class,"RXQA"+UUID.randomUUID().toString().substring(0,8),"Synthetic stock QA",owner);
        UUID src=db.queryForObject("insert into knowledge_source(base_id,source_key) values(?,?) returning id",UUID.class,base,"synthetic-stock-only");
        UUID file=UUID.randomUUID();db.update("insert into knowledge_file(id,owner_id,digest,size_bytes,extension) values(?,?,?,1,'txt')",file,owner,"synthetic");
        UUID rev=db.queryForObject("insert into document_revision(source_id,revision,title,original_file_id,content_digest,extraction_profile,submitted_by,status) values(?,1,'Synthetic QA evidence',?,'synthetic','test',?,'PUBLISHED') returning id",UUID.class,src,file,owner);
        UUID job=db.queryForObject("insert into index_job(revision_id,state,stage) values(?,'SUCCEEDED','REVIEW') returning id",UUID.class,rev);
        db.update("insert into document_artifact(revision_id,job_id,markdown,report,manifest,report_digest) values(?,?,'Synthetic accounting only','{}'::jsonb,'{}'::jsonb,'synthetic')",rev,job);
        UUID chunk=db.queryForObject("insert into knowledge_chunk(revision_id,ordinal,upstream_chunk_id,kind,heading_path,body,embedding_input,input_digest,source_ranges,estimated_tokens) values(?,0,'synthetic','TEXT','[]'::jsonb,'Synthetic accounting only','Synthetic accounting only','synthetic','[]'::jsonb,1) returning id",UUID.class,rev);
        UUID assignment=db.queryForObject("""
            insert into review_assignment(revision_id,reviewer_id,grant_id,assigned_by,expires_at,audience,report_digest,manifest_digest)
            values(?,?,?,?,now()+interval '1 day','ALL','synthetic',encode(sha256(convert_to('{}'::jsonb::text,'UTF8')),'hex')) returning id
            """,UUID.class,rev,reviewer,grant,owner);
        UUID review=db.queryForObject("insert into document_review(assignment_id,revision_id,decision,reason) values(?,?,'APPROVE','Synthetic QA only') returning id",UUID.class,assignment,rev);
        UUID build=db.queryForObject("insert into index_build(source_id,revision_id,review_id,generation,profile,expected_count,status,created_by) values(?,?,?,1,'KEYWORD',1,'PASSED',?) returning id",UUID.class,src,rev,review,owner);
        db.update("insert into active_publication(source_id,revision_id,build_id,published_by) values(?,?,?,?)",src,rev,build,owner);
        fixtureSource = src;
        fixtureBuild = build;
        for(UUID med:medicines)db.update("insert into catalog_evidence(catalog_id,revision_id,build_id,chunk_id) values(?,?,?,?)",med,rev,build,chunk);
    }

    @Test void pendingReviewCoverageAndFirstThresholdAreManagerOnly() throws Exception {
        assertThat(db.queryForObject("select current_database()",String.class)).startsWith("muzhi_qa_");
        var c=client();
        var f=c.fieldSetup();
        UUID med=c.inventoryMedicine(f);
        UUID owner=db.queryForObject("select id from account where login_norm=?",UUID.class,"owner"+c.suffix);
        UUID admin=db.queryForObject("select id from account where login_norm=?",UUID.class,"admin"+c.suffix);
        UUID grant=db.queryForObject("select id from role_grant where farm_id=?::uuid and role='VET' and membership_id=?::uuid",UUID.class,f.farm(),f.vetId());
        evidence(owner,admin,grant,med);
        String path=rx(c,f,null,List.of(med)), coverage=f.path()+"/prescriptions/review-coverage";
        c.token=f.worker();
        c.send("GET",coverage,null,403);
        c.token=f.owner();
        var signals=c.send("GET",coverage,null,200);
        assertThat(signals.size()).isOne();
        assertThat(signals.get(0).size()).isEqualTo(4);
        assertThat(signals.at("/0/candidateAvailable").asBoolean()).isFalse();
        assertThat(signals.at("/0/pending").asLong()).isOne();
        c.send("GET",path,null,404);
        reviewer(c,f);
        c.token=f.owner();
        assertThat(c.send("GET",coverage,null,200).at("/0/candidateAvailable").asBoolean()).isTrue();
        c.token=f.vet();c.version=2;
        String peerId=c.send("GET",path,null,200).at("/candidates/0/memberId").asText();
        c.post(path+"/assign-reviewer", Map.of("reviewerMemberId", peerId));
        c.token=f.owner();
        assertThat(c.send("GET",coverage,null,200).size()).isZero();
        String stock=f.path()+"/medicine-stock",overview=stock+"/overview?days=7";
        UUID entry=db.queryForObject("select entry_id from catalog_revision where id=?",UUID.class,med);
        c.version=0;
        c.send("PUT",stock+"/thresholds",Map.of("medicineEntryId",entry,"unit","box","minimumBalance","1"),200);
        assertThat(c.send("GET",overview,null,200).at("/groups/0/stockStatus").asText()).isEqualTo("OUT_OF_STOCK");
        lot(c,f,med,"A","box","3",LocalDate.now().plusDays(40));
        var group=c.send("GET",overview,null,200).at("/groups/0");
        assertThat(group.path("stockStatus").asText()).isEqualTo("OK");
        assertThat(group.path("prescriptionBalance").asInt()).isEqualTo(3);
        db.update("update catalog_revision set status='ARCHIVED' where id=?",med);
        var old=c.send("GET",overview,null,200).at("/groups/0");
        assertThat(old.path("usableBalance").asInt()).isEqualTo(3);
        assertThat(old.path("prescriptionBalance").asInt(-1)).isZero();
    }

    @Test void multipleLotsAtomicConsumeCorrectAndWarn() throws Exception {
        assertThat(db.queryForObject("select current_database()",String.class)).startsWith("muzhi_qa_");
        var c=client();if(System.getenv("RX_STOCK_QA_SUFFIX")!=null)c.suffix=System.getenv("RX_STOCK_QA_SUFFIX");
        if(System.getenv("RX_STOCK_QA_PASSWORD")!=null)c.password=System.getenv("RX_STOCK_QA_PASSWORD");
        var f=c.fieldSetup();UUID m1=c.inventoryMedicine(f);String peer=reviewer(c,f);
        UUID owner=db.queryForObject("select id from account where login_norm=?",UUID.class,"owner"+c.suffix);
        UUID reviewer=db.queryForObject("select id from account where login_norm=?",UUID.class,"admin"+c.suffix);
        UUID grant=db.queryForObject("select id from role_grant where farm_id=?::uuid and role='VET' and membership_id=?::uuid",UUID.class,f.farm(),f.vetId());
        UUID category=db.queryForObject("insert into catalog_category(kind,name) values('MEDICINE',?) returning id",UUID.class,"stock-second-"+c.suffix);
        UUID entry=db.queryForObject("insert into catalog_entry(kind,code) values('MEDICINE',?) returning id",UUID.class,"SECOND"+c.suffix);
        UUID m2=db.queryForObject("""
            insert into catalog_revision(kind,entry_id,revision,category_id,title,aliases,summary,cautions,submitted_by,reviewer_id,grant_id,expires_at,status)
            values('MEDICINE',?,1,?,'Synthetic second medicine','','stock only','not clinical advice',?,?,?,now()+interval '1 day','PUBLISHED') returning id
            """,UUID.class,entry,category,owner,reviewer,grant);
        evidence(owner,reviewer,grant,m1,m2);
        var today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
        String a=lot(c,f,m1,"QA-A","mL","10.000",today.plusDays(10));
        String b=lot(c,f,m1,"QA-B","mL","5.000",today.plusDays(90));
        String d=lot(c,f,m2,"QA-D","g","4.000",today.plusDays(90));
        String expired=lot(c,f,m1,"QA-EXPIRED","mL","2.000",today.minusDays(1));
        String unknown=lot(c,f,m1,"QA-UNKNOWN","mL","2.000",null);
        String route=rx(c,f,peer,List.of(m1,m2)),rxId=id(route);
        assertThat(balance(a)).isEqualByComparingTo("10.000");
        c.token=f.owner();c.send("GET",route+"/stock-options",null,403);
        c.token=f.vet();c.send("GET",route+"/stock-options",null,403);
        c.token=f.worker();c.epoch=2;c.version=3;
        var opts=c.send("GET",route+"/stock-options",null,200);
        assertThat(opts.path("inventoryRequired").asBoolean()).isTrue();
        assertThat(opts.path("lots").size()).isEqualTo(5);
        db.update("update medicine_stock_lot set recall_reason='fixture' where id=?::uuid",a);
        try {
            assertThat(c.send("GET",route+"/stock-options",null,200).path("lots").toString()).doesNotContain(a);
            var recalled=List.of(allocation(m1,a,"mL","1",1),allocation(m2,d,"g","1",1));
            assertThat(c.send("POST",route+"/execute",execution(recalled),409).path("code").asText()).isEqualTo("LOT_RECALLED");
            assertThat(balance(a)).isEqualByComparingTo("10.000");
        } finally {
            db.update("update medicine_stock_lot set recall_reason=null where id=?::uuid",a);
        }
        assertThat(opts.toString()).contains("EXPIRED","UNKNOWN","EXPIRING","VALID");
        c.send("GET",f.path()+"/medicine-stock/overview",null,403);
        c.send("POST",route+"/execute",execution(null),422);
        var uses=List.of(allocation(m1,a,"mL","2.500",1),allocation(m1,b,"mL","1.250",1),allocation(m2,d,"g","1.000",1));
        var invalid=List.of(allocation(m1,a,"mL","2.500",1),allocation(m2,d,"g","99",1));
        assertThat(c.send("POST",route+"/execute",execution(invalid),409).path("code").asText()).isEqualTo("STOCK_INSUFFICIENT");
        assertThat(balance(a)).isEqualByComparingTo("10");assertThat(balance(d)).isEqualByComparingTo("4");
        for(var bad:List.of(expired,unknown)){
            var result=c.send("POST",route+"/execute",execution(List.of(allocation(m1,bad,"mL","1",1),allocation(m2,d,"g","1",1))),409);
            assertThat(result.path("code").asText()).isEqualTo(bad.equals(expired)?"STOCK_EXPIRED":"STOCK_EXPIRY_UNKNOWN");
        }
        assertThat(c.send("POST",route+"/execute",execution(List.of(allocation(m1,a,"g","1",1),allocation(m2,d,"g","1",1))),422).path("code").asText()).isEqualTo("INVALID_STOCK_ALLOCATION");
        assertThat(c.send("POST",route+"/execute",execution(List.of(allocation(m1,a,"mL","1",0),allocation(m2,d,"g","1",1))),412).path("code").asText()).isEqualTo("STOCK_VERSION_MISMATCH");
        UUID otherFarm=db.queryForObject("insert into farm(code,name,timezone,status) values(?,?,?,?) returning id",UUID.class,"OTHER"+c.suffix,"Synthetic other farm","Asia/Shanghai","ACTIVE");
        UUID medEntry=db.queryForObject("select entry_id from catalog_revision where id=?",UUID.class,m1);
        String alien=db.queryForObject("insert into medicine_stock_lot(farm_id,medicine_entry_id,medicine_revision_id,lot_no,unit,expires_on) values(?,?,?,?,?,?) returning id",UUID.class,otherFarm,medEntry,m1,"OTHER","mL",today.plusDays(10)).toString();
        c.send("POST",route+"/execute",execution(List.of(allocation(m1,alien,"mL","1",0),allocation(m2,d,"g","1",1))),404);
        assertThat(db.queryForObject("select count(*) from prescription_event where prescription_id=?::uuid and action='EXECUTE'",Long.class,rxId)).isZero();

        var payload=execution(uses);c.key=UUID.randomUUID().toString();String key=c.key;
        // Two simultaneous exact requests share a receipt and produce one atomic set of debits.
        try(var executor=Executors.newFixedThreadPool(2)){
            CountDownLatch go=new CountDownLatch(1);
            Callable<Integer> run=()->{go.await();return mvc.perform(post("/api/v1"+route+"/execute")
                .header("Authorization","Bearer "+f.worker()).header("X-Context-Version",2)
                .header("If-Match","\"3\"").header("Idempotency-Key",key)
                .contentType("application/json").content(json.writeValueAsBytes(payload))).andReturn().getResponse().getStatus();};
            var t1=executor.submit(run);var t2=executor.submit(run);go.countDown();
            assertThat(t1.get(20,TimeUnit.SECONDS)).isEqualTo(200);assertThat(t2.get(20,TimeUnit.SECONDS)).isEqualTo(200);
        }
        assertThat(balance(a)).isEqualByComparingTo("7.500");assertThat(balance(b)).isEqualByComparingTo("3.750");assertThat(balance(d)).isEqualByComparingTo("3");
        assertThat(db.queryForObject("select count(*) from medicine_stock_event where prescription_id=?::uuid",Long.class,rxId)).isEqualTo(3);
        c.post(route+"/execute",payload);assertThat(balance(a)).isEqualByComparingTo("7.500");
        assertThat(c.send("GET",route,null,200).path("events").asText()).contains("TRACKED","QA-A","stockEventId","quantity","2.500");
        c.key=null;c.token=f.owner();c.version=2;
        var sourceRoute=f.path()+"/medicine-stock/prescriptions/"+rxId;
        var source=c.send("GET",sourceRoute+"/source",null,200);
        assertThat(source.path("consumptions").size()).isEqualTo(3);
        var firstEvent=c.send("GET",f.path()+"/medicine-stock/lots/"+a+"/events",null,200).get(0);
        assertThat(firstEvent.path("sourceType").asText()).isEqualTo("PRESCRIPTION");
        assertThat(c.send("POST",f.path()+"/medicine-stock/lots/"+a+"/events",Map.of("kind","REVERSAL","reversedEventId",firstEvent.path("id").asText(),"reason","Synthetic invalid standalone"),409).path("code").asText()).isEqualTo("STOCK_PRESCRIPTION_LINKED");
        var correction=Map.of("expectedSourceId",source.path("latestSourceId").asText(),"reason","Synthetic actual lot reconciliation",
            "consumptions",List.of(allocation(m1,a,"mL","3",2),allocation(m2,d,"g","2",2)));
        c.key=UUID.randomUUID().toString();c.post(sourceRoute+"/corrections",correction);c.post(sourceRoute+"/corrections",correction);c.key=null;
        assertThat(balance(a)).isEqualByComparingTo("7");assertThat(balance(b)).isEqualByComparingTo("5");assertThat(balance(d)).isEqualByComparingTo("2");
        assertThat(db.queryForObject("select count(*) from medicine_stock_event where prescription_id=?::uuid",Long.class,rxId)).isEqualTo(8);
        assertThat(db.queryForObject("select count(*) from prescription_event where prescription_id=?::uuid and action='EXECUTE'",Long.class,rxId)).isOne();
        assertThat(c.send("GET",sourceRoute+"/source",null,200).path("consumptions").size()).isEqualTo(2);
        c.send("POST",sourceRoute+"/corrections",correction,409);
        c.version=0;c.send("PUT",f.path()+"/medicine-stock/thresholds",Map.of("medicineEntryId",medEntry,"unit","mL","minimumBalance","15.000"),200);
        UUID entry2=db.queryForObject("select entry_id from catalog_revision where id=?",UUID.class,m2);
        c.version=0;c.send("PUT",f.path()+"/medicine-stock/thresholds",Map.of("medicineEntryId",entry2,"unit","g","minimumBalance","0"),200);
        var overview=c.send("GET",f.path()+"/medicine-stock/overview?days=7",null,200);
        assertThat(overview.path("groups").size()).isEqualTo(2);
        assertThat(overview.path("trend").size()).isEqualTo(14);
        assertThat(overview.path("summary").path("expiredLotCount").asInt()).isOne();
        assertThat(overview.path("summary").path("unknownExpiryLotCount").asInt()).isOne();
        assertThat(overview.path("summary").path("lowGroupCount").asInt()).isOne();
        assertThat(overview.path("summary").path("outOfStockGroupCount").asInt()).isZero();
        assertThat(overview.toString()).doesNotContain("Synthetic actual execution accounting");
        c.send("PUT",f.path()+"/medicine-stock/thresholds",Map.of("medicineEntryId",medEntry,"unit","mL","minimumBalance","5"),412);
        // Unknown expiry may be confirmed once by the manager using a physical date;
        // this changes no amount and does not invent a stock movement.
        c.version=1;c.send("PUT",f.path()+"/medicine-stock/lots/"+unknown+"/expiry",
            Map.of("expiresOn",today.plusDays(60).toString(),"reason","Synthetic label verified"),200);
        c.send("PUT",f.path()+"/medicine-stock/lots/"+unknown+"/expiry",
            Map.of("expiresOn",today.plusDays(61).toString(),"reason","Invalid second confirmation"),409);
        assertThat(balance(unknown)).isEqualByComparingTo("2");
        String uiA=lot(c,f,m1,"QA-WEB-A","mL","10",today.plusDays(60)),uiB=lot(c,f,m2,"QA-WEB-B","g","10",today.plusDays(60));
        String mobileA=lot(c,f,m1,"QA-MOBILE-A","mL","10",today.plusDays(60)),mobileB=lot(c,f,m2,"QA-MOBILE-B","g","10",today.plusDays(60));
        // Two separate approved synthetic prescriptions so browser and miniapp cannot
        // consume the same test task or chosen lot versions.
        String fresh=rx(c,f,peer,List.of(m1,m2));
        String mobile=rx(c,f,peer,List.of(m1,m2));
        System.out.println("RX_STOCK_QA "+f.farm()+" "+id(fresh)+" "+id(mobile)+" "+uiA+" "+uiB+" "+mobileA+" "+mobileB+" "+("staff"+c.suffix)+" "+("owner"+c.suffix));
    }
}
