package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import com.fasterxml.jackson.databind.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties="jdocindex.directory=target/advanced-analytics-test-index")
@org.springframework.transaction.annotation.Transactional
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="PIGHEALTH_DB_TEST",matches="true")
class AdvancedAnalyticsTest {
    @Autowired MockMvc mvc; @Autowired JdbcTemplate db; @Autowired ObjectMapper json;
    @Autowired com.linyi.pighealth.health.service.InspectionDispatch dispatch;
    FarmAccessTest client(){var c=new FarmAccessTest();c.mvc=mvc;c.db=db;c.json=json;c.dispatch=dispatch;return c;}
    String open(FarmAccessTest c,FarmAccessTest.Field f)throws Exception {
        c.epoch=2;String incident=c.claim(f);
        c.post(incident+"/open-case",Map.of("reason","Synthetic QA"));
        String id=incident.substring(incident.lastIndexOf('/')+1);
        return f.path()+"/cases/"+db.queryForObject("select case_id from case_incident where incident_id=?::uuid and ended_at is null",UUID.class,id);
    }
    private UUID disease(FarmAccessTest c,FarmAccessTest.Field f) {
        UUID owner=db.queryForObject("select id from account where login_norm=?",UUID.class,"owner"+c.suffix);
        UUID reviewer=db.queryForObject("select id from account where login_norm=?",UUID.class,"admin"+c.suffix);
        UUID grant=db.queryForObject("select id from role_grant where farm_id=?::uuid and role='VET' and membership_id=?::uuid",UUID.class,f.farm(),f.vetId());
        UUID cat=db.queryForObject("insert into catalog_category(kind,name) values('DISEASE',?) returning id",UUID.class,"Synthetic category "+c.suffix);
        UUID entry=db.queryForObject("insert into catalog_entry(kind,code) values('DISEASE',?) returning id",UUID.class,"QA"+c.suffix);
        UUID disease=db.queryForObject("""
            insert into catalog_revision(kind,entry_id,revision,category_id,title,aliases,summary,cautions,submitted_by,
            reviewer_id,grant_id,expires_at,status)
            values('DISEASE',?,1,?,'Synthetic disease','','Synthetic only','No clinical advice',?,?,?,now()+interval '1 day','PUBLISHED') returning id
            """,UUID.class,entry,cat,owner,reviewer,grant);
        // Synthetic evidence fixture satisfies the real catalog_origin view. Never creates actual clinical knowledge.
        UUID base=db.queryForObject("insert into knowledge_base(code,title,audience,created_by) values(?,?,'ALL',?) returning id",UUID.class,"ANQA"+UUID.randomUUID().toString().substring(0,8),"Synthetic analytics QA",owner);
        UUID src=db.queryForObject("insert into knowledge_source(base_id,source_key) values(?,?) returning id",UUID.class,base,"synthetic-disease-only");
        UUID file=UUID.randomUUID();db.update("insert into knowledge_file(id,owner_id,digest,size_bytes,extension) values(?,?,?,1,'txt')",file,owner,"synthetic");
        UUID rev=db.queryForObject("insert into document_revision(source_id,revision,title,original_file_id,content_digest,extraction_profile,submitted_by,status) values(?,1,'Synthetic QA source',?,'synthetic','test',?,'PUBLISHED') returning id",UUID.class,src,file,owner);
        UUID job=db.queryForObject("insert into index_job(revision_id,state,stage) values(?,'SUCCEEDED','REVIEW') returning id",UUID.class,rev);
        db.update("insert into document_artifact(revision_id,job_id,markdown,report,manifest,report_digest) values(?,?,'Synthetic only','{}'::jsonb,'{}'::jsonb,'synthetic')",rev,job);
        UUID chunk=db.queryForObject("insert into knowledge_chunk(revision_id,ordinal,upstream_chunk_id,kind,heading_path,body,embedding_input,input_digest,source_ranges,estimated_tokens) values(?,0,'synthetic','TEXT','[]'::jsonb,'Synthetic only','Synthetic only','synthetic','[]'::jsonb,1) returning id",UUID.class,rev);
        UUID assignment=db.queryForObject("""
            insert into review_assignment(revision_id,reviewer_id,grant_id,assigned_by,expires_at,audience,report_digest,manifest_digest)
            values(?,?,?,?,now()+interval '1 day','ALL','synthetic',encode(sha256(convert_to('{}'::jsonb::text,'UTF8')),'hex')) returning id
            """,UUID.class,rev,reviewer,grant,owner);
        UUID review=db.queryForObject("insert into document_review(assignment_id,revision_id,decision,reason) values(?,?,'APPROVE','Synthetic only') returning id",UUID.class,assignment,rev);
        UUID build=db.queryForObject("insert into index_build(source_id,revision_id,review_id,generation,profile,expected_count,status,created_by) values(?,?,?,1,'KEYWORD',1,'PASSED',?) returning id",UUID.class,src,rev,review,owner);
        db.update("insert into active_publication(source_id,revision_id,build_id,published_by) values(?,?,?,?)",src,rev,build,owner);
        db.update("insert into catalog_evidence(catalog_id,revision_id,build_id,chunk_id) values(?,?,?,?)",disease,rev,build,chunk);
        return disease;
    }
    Map<String,Object> classify(JsonNode state,int expected,String kind,UUID catalog,String note) {
        var m=new HashMap<String,Object>();
        m.put("roundId",state.path("roundId").asText());m.put("expectedRevision",expected);
        m.put("classification",kind);m.put("catalogRevisionId",catalog);m.put("confirmationNoteId",note);
        m.put("reason","Synthetic QA only");return m;
    }
    long sum(JsonNode points,String field) { long n=0;for(var row:points)n+=row.path(field).asLong();return n; }
    @Autowired com.linyi.pighealth.farm.service.HealthSignalService signals;

    @Test void sensorSamplesAreScopedAndOrderedByCollectionTime() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class)).startsWith("muzhi_qa_");
        var c = client();
        var f = c.fieldSetup();
        var url = f.path() + "/sensors";
        var config = Map.of("penId", f.pen(), "code", "H-01", "metric", "HUMIDITY", "maxAge", 60);
        c.token = f.worker();
        c.send("POST", url, config, 403);
        c.send("GET", url, null, 403);
        c.token = f.owner();
        var id = c.post(url, config).asText();
        var samples = url + "/" + id + "/samples";
        assertThat(c.send("GET",url,null,200).at("/0/state").asText()).isEqualTo("UNKNOWN");
        var now = OffsetDateTime.now().minusMinutes(1);
        c.send("POST",samples,Map.of("sampledAt",now.toString(),"quality","VALID","reading",101),422);
        c.post(samples,Map.of("sampledAt",now.minusHours(3).toString(),"quality","VALID","reading",45));
        assertThat(c.send("GET",url,null,200).at("/0/state").asText()).isEqualTo("STALE");
        var latest = Map.of("sampledAt",now.toString(),"quality","SUSPECT","reading",51);
        c.post(samples,latest);
        c.send("POST",samples,latest,409);
        c.post(samples,Map.of("sampledAt",now.minusMinutes(2).toString(),"quality","VALID","reading",47));
        var row = c.send("GET",url,null,200).get(0);
        assertThat(row.path("state").asText()).isEqualTo("SUSPECT");
        assertThat(row.path("reading").asInt()).isEqualTo(51);
        var other = client();
        var second = other.fieldSetup();
        other.token = second.owner();
        other.send("POST",second.path()+"/sensors/"+id+"/samples",latest,404);
        other.send("POST",second.path()+"/sensors",config,409);
        assertThat(other.send("GET",second.path()+"/sensors",null,200).size()).isZero();
    }

    @Test void stockLedgerPaginatesEventsAndSeparatesOccurrenceFromBooking() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class)).startsWith("muzhi_qa_");
        var c = client();
        var f = c.fieldSetup();
        String path = f.path() + "/stock-events", page = path + "/page";
        c.token = f.worker();
        c.send("GET", page, null, 403);
        c.token = f.owner();
        c.send("GET", page + "?limit=101", null, 400);
        c.send("GET", page + "?eventId=" + UUID.randomUUID(), null, 404);
        var source = Map.of("batchId", f.batch(), "penId", f.pen(), "version", 1);
        var when = java.time.OffsetDateTime.now().minusDays(1).withNano(0);
        var body = new java.util.HashMap<String, Object>();
        body.put("source",source);
        body.put("reason","Synthetic sale");
        body.put("count",3);
        body.put("exitCategory","SALE");
        body.put("occurredAt",when.plusDays(2).toString());
        c.send("POST",path,body,422);
        body.put("occurredAt",when.toString());
        body.put("exitCategory","invalid");
        c.send("POST",path,body,422);
        body.put("exitCategory","SALE");
        c.key = UUID.randomUUID().toString();
        String event = c.post(path,body).asText();
        assertThat(c.post(path,body).asText()).isEqualTo(event);
        body.put("exitCategory","CULL");
        c.send("POST",path,body,409);
        c.key = null;
        c.version = 1;
        c.post(path + "/" + event + "/corrections", Map.of("count", 2, "reason", "confirmed sale"));
        String pen = c.post(f.path()+"/pens",Map.of("houseId",f.house(),"code","P2","name","other")).asText();
        var moved = c.post(path,Map.of("source",Map.of("batchId",f.batch(),"penId",f.pen(),"version",3),
                "target",Map.of("batchId",f.batch(),"penId",pen,"version",0),"count",1,"reason","test")).asText();
        var first = c.send("GET",page+"?limit=1",null,200);
        assertThat(first.path("items").size()).isEqualTo(2);
        assertThat(first.at("/nextCursor").asText()).isEqualTo(moved);
        assertThat(first.at("/exits/0/category").asText()).isEqualTo("SALE");
        assertThat(first.at("/exits/0/heads").asInt()).isEqualTo(2);
        var older = c.send("GET",page+"?cursor="+moved,null,200);
        assertThat(older.path("items").size()).isEqualTo(3);
        var selected = c.send("GET",page+"?eventId="+event,null,200).at("/items/0");
        assertThat(selected.path("id").asText()).isEqualTo(event);
        assertThat(selected.path("effectiveCount").asInt()).isEqualTo(2);
        assertThat(java.time.OffsetDateTime.parse(selected.path("occurredAt").asText()).toInstant())
                .isEqualTo(when.toInstant());
        assertThat(java.time.OffsetDateTime.parse(selected.path("happenedAt").asText()).toInstant())
                .isAfter(when.toInstant());
        // Replay the last transfer in alternating directions to exceed the old 200-row boundary.
        for (int round = 0; round < 100; round++) {
            var home = Map.of("batchId",f.batch(),"penId",f.pen(),"version",4+round);
            var away = Map.of("batchId",f.batch(),"penId",pen,"version",1+round);
            c.post(path,Map.of("source",round%2==0 ? away : home,"target",round%2==0 ? home : away,
                    "count",1,"reason","synthetic transfer"));
        }
        var hundred = c.send("GET",page+"?limit=100",null,200);
        assertThat(hundred.path("items").size()).isEqualTo(200);
        var prior = c.send("GET",page+"?limit=1&cursor="+hundred.path("nextCursor").asText(),null,200);
        assertThat(prior.path("items").size()).isEqualTo(2);
        assertThat(prior.at("/items/0/id").asText()).isEqualTo(moved);
        assertThat(prior.at("/items/1/id").asText()).isEqualTo(moved);
        assertThat(c.send("GET",page+"?eventId="+event,null,200).at("/items/0/id").asText()).isEqualTo(event);
        var other = client();
        var second = other.fieldSetup();
        other.token = second.owner();
        other.send("GET",second.path()+"/stock-events/page?eventId="+event,null,404);
    }

    @Test void signalScanCatchesPreviousFarmDayAndPreservesSnapshotAfterWithdrawal() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class)).startsWith("muzhi_qa_");
        var c = client();
        var f = c.fieldSetup();
        String path = f.path() + "/health-signals", root = f.path() + "/incidents";
        c.token = f.owner();
        c.version = 0;
        c.post(path+"/rule",Map.of("penLimit",2,"expectedVersion",0));
        c.token = f.worker();
        String incident = "";
        for (int i = 0; i < 2; i++) {
            var body = f.report();
            body.put("priority", "NORMAL");
            incident = c.send("POST", root, body, 201).get("id").asText();
        }
        db.update("update incident set received_at=received_at-interval '24 hours', occurred_at=occurred_at-interval '24 hours' where farm_id=?::uuid", f.farm());
        db.update("update health_signal_rule set last_scanned_day=last_scanned_day-1 where farm_id=?::uuid", f.farm());
        signals.scan();
        signals.scan();
        c.version = 1;
        c.post(root+"/"+incident+"/withdraw",Map.of("reason","synthetic report"));
        c.token = f.owner();
        var list = c.send("GET",path,null,200).path("entries");
        assertThat(list.size()).isOne();
        assertThat(list.at("/0/observed").asInt()).isEqualTo(2);
        assertThat(list.at("/0/currentCount").asInt()).isOne();
        assertThat(list.at("/0/withdrawn").asBoolean()).isTrue();
        assertThat(list.at("/0/status").asText()).isEqualTo("OPEN");
    }

    @Test void dailySignalsRespectScopeAndOnlyDispatchOnce() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class)).startsWith("muzhi_qa_");
        var c = client();
        var f = c.fieldSetup();
        String selectedCase = open(c, f);
        open(c, f);
        String path = f.path() + "/health-signals";
        var rule = Map.of("penLimit", 2, "crossLimit", 2, "expectedVersion", 0);
        c.version = 0;
        c.token = f.worker();
        c.send("GET", path, null, 403);
        c.send("POST", path + "/rule", rule, 403);
        c.token = f.owner();
        assertThat(c.send("GET", path, null, 200).path("entries").size()).isZero();
        c.post(path + "/rule", rule);
        c.send("POST", path + "/rule", rule, 412);
        signals.scan();
        var entries = c.send("GET", path, null, 200).path("entries");
        assertThat(entries.size()).isOne();
        var first = entries.get(0);
        assertThat(first.path("observed").asInt()).isGreaterThanOrEqualTo(2);
        String resolve = path + "/" + first.path("id").asText() + "/resolve";
        var decision = Map.of("result", "VERIFIED", "reason", "synthetic");
        c.version = first.path("version").asInt();
        c.token = f.vet();
        c.send("POST", resolve, decision, 403);
        c.token = f.owner();
        String transfer = resolve.replace("/resolve","/transfer");
        String number = db.queryForObject("select case_no from clinical_case where id=?::uuid",String.class,
                selectedCase.substring(selectedCase.lastIndexOf('/')+1));
        var move = Map.of("caseNo",number,"reason","QA handoff");
        c.send("POST",transfer,Map.of("caseNo","unknown","reason","QA"),412);
        c.token=f.vet();
        c.send("POST",transfer,move,403);
        assertThat(c.send("GET",path,null,200).path("entries").size()).isZero();
        c.token=f.owner();
        c.post(transfer,move);
        c.send("POST",transfer,move,412);
        c.token=f.vet();
        var assigned=c.send("GET",path,null,200).at("/entries/0");
        assertThat(assigned.path("caseNo").asText()).isEqualTo(number);
        c.version=assigned.path("version").asInt();
        c.post(resolve, decision);
        c.token=f.owner();
        c.send("POST", resolve, decision, 412);
        signals.scan();
        entries = c.send("GET", path, null, 200).path("entries");
        assertThat(entries.size()).isOne();
        assertThat(entries.at("/0/status").asText()).isEqualTo("DONE");
    }

    @Test void actualMultiDimensionDiseaseAndExport() throws Exception {
        assertThat(db.queryForObject("select current_database()",String.class)).startsWith("muzhi_qa_");
        var c=client();
        if(System.getenv("ANALYTICS_QA_SUFFIX")!=null)c.suffix=System.getenv("ANALYTICS_QA_SUFFIX");
        if(System.getenv("ANALYTICS_QA_PASSWORD")!=null)c.password=System.getenv("ANALYTICS_QA_PASSWORD");
        var f=c.fieldSetup();UUID catalog=disease(c,f);
        String first=open(c,f), second=open(c,f), third=open(c,f), fourth=open(c,f), fifth=open(c,f);
        c.token=f.vet();c.epoch=2;
        var a=c.send("GET",first+"/disease-assessments",null,200);
        assertThat(a.path("options").toString()).contains(catalog.toString());
        var suspected=classify(a,0,"SUSPECTED",catalog,null);
        c.key=UUID.randomUUID().toString();
        assertThat(c.post(first+"/disease-assessments",suspected)).isEqualTo(c.post(first+"/disease-assessments",suspected));
        c.key=null;c.send("POST",first+"/disease-assessments",suspected,412);
        assertThat(c.send("GET",first+"/disease-assessments",null,200).path("history").size()).isOne();

        var b=c.send("GET",second,null,200);c.version=b.path("rowVersion").asInt();
        String confirmation=c.post(second+"/notes",Map.of("kind","CONFIRMATION","body","Synthetic professional record only")).asText();
        var bState=c.send("GET",second+"/disease-assessments",null,200);
        c.send("POST",second+"/disease-assessments",classify(bState,0,"CONFIRMED",catalog,UUID.randomUUID().toString()),409);
        c.post(second+"/disease-assessments",classify(bState,0,"CONFIRMED",catalog,confirmation));

        var d=c.send("GET",fourth+"/disease-assessments",null,200);
        c.post(fourth+"/disease-assessments",classify(d,0,"SUSPECTED",catalog,null));
        c.post(fourth+"/disease-assessments",classify(d,1,"WITHDRAWN",null,null));
        assertThat(c.send("GET",fourth+"/disease-assessments",null,200).path("history").size()).isEqualTo(2);

        var e=c.send("GET",fifth,null,200);c.version=e.path("rowVersion").asInt();
        String eNote=c.post(fifth+"/notes",Map.of("kind","CONFIRMATION","body","Synthetic first confirmation")).asText();
        var eState=c.send("GET",fifth+"/disease-assessments",null,200);
        c.post(fifth+"/disease-assessments",classify(eState,0,"CONFIRMED",catalog,eNote));
        assertThat(c.send("GET",second,null,200).at("/related/0/id").asText()).isEqualTo(e.path("id").asText());
        c.version++;c.post(fifth+"/notes",Map.of("kind","CONFIRMATION","body","Synthetic replaced confirmation"));
        assertThat(c.send("GET",second,null,200).path("related").size()).isZero();
        c.token=f.owner();
        c.send("GET",first+"/disease-assessments",null,404);
        c.send("POST",first+"/disease-assessments",suspected,404);
        String path=f.path()+"/reports/advanced";
        c.version=1;String house2=c.post(f.path()+"/houses",Map.of("code","H2","name","Empty synthetic barn")).asText();
        String pen2=c.post(f.path()+"/pens",Map.of("code","P2","name","Empty synthetic pen","houseId",house2)).asText();
        // Real workflow paths for a closed incident, timely inspection and partial prevention.
        String incident=c.claim(f);c.post(incident+"/close",Map.of("reason","Synthetic","feedback","Synthetic closed"));
        c.token=f.owner();c.version=1;
        String check=c.post(f.path()+"/inspection-plans",Map.of("name","Synthetic elapsed inspection","cadenceDays",0,
            "deadlineMinutes",30,"memberId",f.workerId(),"batchId",f.batch(),"penId",f.pen(),"checklist",List.of("check"))).asText();
        dispatch.tick();String task=c.send("GET",f.path()+"/inspection-tasks",null,200).get(0).path("id").asText();
        c.token=f.worker();c.version=1;c.post(f.path()+"/inspection-tasks/"+task+"/start",Map.of());c.version=2;
        c.post(f.path()+"/inspection-tasks/"+task+"/submit",Map.of("clientEventId",UUID.randomUUID(),
            "observedAt",OffsetDateTime.now().toString(),"observedCount",10,"answers",List.of("NORMAL"),"outcome","NORMAL"));
        db.update("update work_item set due_at=closed_at where kind='INSPECTION' and source_id=?::uuid",task);
        // Shift the recorded synthetic target's deadline into the elapsed window after genuine feedback.
        var clock=OffsetDateTime.now();String plans=f.path()+"/prevention-plans",targets=f.path()+"/prevention-targets";
        c.token=f.vet();c.version=1;
        String plan=c.post(plans,Map.of("title","Synthetic prevention","batchId",f.batch(),"code","ANQA",
          "windowStart",clock.minusHours(1).toString(),"windowEnd",clock.plusHours(3).toString(),"reviewRequired","Synthetic only",
          "medicated",false,"targets",List.of(Map.of("penId",f.pen(),"locationVersion",1,"count",12)))).asText();
        c.post(plans+"/"+plan+"/confirm",Map.of());
        String targetId=c.send("GET",targets,null,200).at("/0/id").asText(),target=targets+"/"+targetId;
        c.token=f.owner();c.version=2;c.post(target+"/assign",Map.of("memberId",f.workerId()));
        c.token=f.worker();c.version=3;c.post(target+"/feedback",Map.of("completed",5,"occurredAt",OffsetDateTime.now().toString(),"reason","Synthetic partial"));
        db.update("update prevention_target set window_end=clock_timestamp()-interval '1 minute' where id=?::uuid",targetId);
        c.token=f.owner();
        var all=c.send("GET",path,null,200);
        assertThat(all.path("daily").size()).isEqualTo(7);
        assertThat(sum(all.path("daily"),"incidentReported")).isEqualTo(6);
        assertThat(sum(all.path("daily"),"incidentClosed")).isOne();
        assertThat(sum(all.path("daily"),"inspectionDue")).isOne();
        assertThat(sum(all.path("daily"),"inspectionDone")).isOne();
        assertThat(sum(all.path("daily"),"inspectionTimely")).isOne();
        assertThat(sum(all.path("daily"),"preventionDue")).isEqualTo(12);
        assertThat(sum(all.path("daily"),"preventionCompleted")).isEqualTo(5);
        assertThat(sum(all.path("daily"),"roundOpened")).isEqualTo(5);
        Map<String,Long> states=new HashMap<>();
        for(var r:all.path("diseases"))states.merge(r.path("classification").asText(),r.path("count").asLong(),Long::sum);
        assertThat(states).containsExactlyInAnyOrderEntriesOf(Map.of("SUSPECTED",1L,"CONFIRMED",1L,"UNREGISTERED",1L,"WITHDRAWN",1L,"STALE_CONFIRMATION",1L));
        assertThat(all.at("/efficiency/0/population").asLong()).isEqualTo(6);
        assertThat(all.at("/efficiency/0/completed").asLong()).isEqualTo(6);
        assertThat(all.at("/efficiency/0/durationSamples").asLong()).isEqualTo(6);
        assertThat(all.at("/efficiency/1/durationSamples").asLong()).isOne();
        assertThat(all.at("/efficiency/1/medianSeconds").isNumber()).isTrue();
        assertThat(all.toString()).doesNotContain("Synthetic professional record only","Synthetic QA only","authorId","caseNo");
        var penScope=c.send("GET",path+"?penId="+f.pen()+"&houseId="+f.house(),null,200);
        assertThat(sum(penScope.path("daily"),"roundOpened")).isEqualTo(5);
        var zero=c.send("GET",path+"?penId="+pen2+"&houseId="+house2,null,200);
        assertThat(sum(zero.path("daily"),"incidentReported")).isZero();assertThat(zero.path("diseases").size()).isZero();
        assertThat(zero.at("/efficiency/0/medianSeconds").isNull()).isTrue();
        c.send("GET",path+"?houseId="+house2+"&penId="+f.pen(),null,404);
        c.send("GET",path+"?penId="+UUID.randomUUID(),null,404);
        c.send("GET",path+"?from=2025-01-01&to=2026-12-26",null,422);
        c.token=f.vet();c.send("GET",path,null,403);
        c.token=f.worker();c.send("GET",path,null,403);c.send("GET",first+"/disease-assessments",null,404);
        c.token=f.owner();String url=f.path()+"/exports";
        var input=Map.of("advanced",Map.of("from",all.path("from").asText(),"to",all.path("to").asText(),"houseId",f.house(),"penId",f.pen()));
        c.send("POST",url,input,403);
        String admin=c.sign("admin"),grant=null;
        for(var row:c.send("GET","/platform/report-permissions",null,200))if(row.path("login").asText().equals("owner"+c.suffix))grant=row.path("grantId").asText();
        assertThat(grant).isNotNull();
        String permission=c.post("/platform/report-permissions",Map.of("grantId",grant,"enable",true,"reason","Synthetic QA")).asText();
        c.token=f.owner();c.epoch=2;
        String report=url+"/"+c.post(url,input).asText();c.post(report+"/generate",Map.of());
        String csv=c.reportCsv(report);assertThat(csv).contains("疾病分布","Synthetic disease","专业确认","疑似","处置效率","按日趋势")
          .doesNotContain("Synthetic professional record only","Synthetic QA only",first,f.pen(),f.house());
        var downloaded=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1"+report+"/content?blob=true")
          .header("Authorization","Bearer "+c.token).header("X-Context-Version",2)).andReturn().getResponse();
        assertThat(downloaded.getStatus()).isEqualTo(200);
        assertThat(downloaded.getContentType()).startsWith("text/csv");
        assertThat(downloaded.getHeader("Content-Disposition")).isNull();
        assertThat(downloaded.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(downloaded.getHeader("Cache-Control")).contains("no-store");
        assertThat(downloaded.getContentAsByteArray()).isEqualTo(csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var attachment=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1"+report+"/content")
          .header("Authorization","Bearer "+c.token).header("X-Context-Version",2)).andReturn().getResponse();
        assertThat(attachment.getHeader("Content-Disposition")).startsWith("attachment;");
        assertThat(attachment.getContentAsByteArray()).isEqualTo(downloaded.getContentAsByteArray());
        c.token=admin;c.epoch=1;
        c.post("/platform/report-permissions",Map.of("grantId",grant,"permissionId",permission,"enable",false,"reason","Synthetic revoke"));
        c.token=f.owner();c.epoch=2;c.send("GET",report+"/content",null,403);c.send("GET",report+"/content?blob=true",null,403);
        c.token="";c.send("GET",path,null,401);
        c.token=f.owner();c.epoch=2;
        db.update("update farm set status='FROZEN' where id=?::uuid",f.farm());
        try{c.send("GET",path,null,404);}finally{db.update("update farm set status='ACTIVE' where id=?::uuid",f.farm());}
        System.out.println("ANALYTICS_FIXTURE "+f.farm()+" owner"+c.suffix+" vet"+c.suffix);
    }
}
