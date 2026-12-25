package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties="jdocindex.directory=target/digital-screen-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="PIGHEALTH_DB_TEST",matches="true")
class DigitalScreenSnapshotTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired com.linyi.pighealth.health.service.InspectionDispatch dispatch;

    FarmAccessTest client() {
        var c=new FarmAccessTest();c.mvc=mvc;c.db=db;c.json=json;c.dispatch=dispatch;return c;
    }

    @Test void emptyFarmHasCalendarZerosAndUndefinedRates() throws Exception {
        assertThat(db.queryForObject("select current_database()",String.class)).startsWith("muzhi_qa_");
        var c=client();c.setup();c.sign("admin");var invitation=c.register("EMPTY");
        c.sign("owner");c.accept(invitation);c.select(invitation.path("id").asText());
        String path="/farms/"+invitation.path("id").asText()+"/digital-screen";
        var empty=c.send("GET",path+"?days=14",null,200);
        assertThat(empty.path("trend").size()).isEqualTo(14);
        assertThat(empty.at("/stock/stockCount").asLong()).isZero();
        assertThat(empty.at("/stock/houses").size()).isZero();
        assertThat(empty.at("/inspection/completionRate").isNull()).isTrue();
        assertThat(empty.at("/inspection/timelyRate").isNull()).isTrue();
        assertThat(empty.at("/prevention/completionRate").isNull()).isTrue();
        assertThat(empty.at("/medicine/byUnit").size()).isZero();
        assertThat(empty.at("/health/recentActive").size()).isZero();
        assertThat(empty.at("/cases/phaseCounts").size()).isEqualTo(6);
        for(var point:empty.path("trend")) for(var field:List.of("reportedIncidents","closedIncidents",
                "inspectionDue","inspectionDone","inspectionTimely","newCases","closedCases","preventionExecutedCount"))
            assertThat(point.path(field).asLong()).as(field).isZero();
        c.send("GET",path+"?days=8",null,422);
    }

    @Test void actualBusinessMetricsAndIsolation() throws Exception {
        assertThat(db.queryForObject("select current_database()",String.class)).startsWith("muzhi_qa_");
        var c=client();
        if(System.getenv("DIGITAL_SCREEN_QA_SUFFIX")!=null)c.suffix=System.getenv("DIGITAL_SCREEN_QA_SUFFIX");
        if(System.getenv("DIGITAL_SCREEN_QA_PASSWORD")!=null)c.password=System.getenv("DIGITAL_SCREEN_QA_PASSWORD");
        var f=c.fieldSetup();String path=f.path(),screen=path+"/digital-screen";
        c.token=f.owner();c.epoch=2;
        String h2=c.post(path+"/houses",Map.of("code","H2","name","Synthetic west barn")).asText();
        String p2=c.post(path+"/pens",Map.of("code","P2","name","Synthetic recorded pen","houseId",h2)).asText();
        c.post(path+"/pens",Map.of("code","P3","name","Synthetic unrecorded pen","houseId",h2));
        c.post(path+"/stock-events",Map.of("target",Map.of("batchId",f.batch(),"penId",p2,"version",0),"count",10,"reason","Synthetic receive"));

        // Real report/triage lifecycle; a duplicate must not inflate the chart.
        String active=c.claim(f);
        String activeId=active.substring(active.lastIndexOf('/')+1);
        String duplicate=c.claim(f);c.post(duplicate+"/link",Map.of("reason","Synthetic duplicate","targetIncidentId",activeId));
        String closed=c.claim(f);c.post(closed+"/close",Map.of("reason","Synthetic closed","feedback","Synthetic closed"));
        String caseIncident=c.claim(f);c.post(caseIncident+"/open-case",Map.of("reason","Synthetic case"));
        String secondCase=c.claim(f);c.post(secondCase+"/open-case",Map.of("reason","Synthetic second case"));
        // Isolated clock-state setup for the second case (no professional certification).
        String secondId=secondCase.substring(secondCase.lastIndexOf('/')+1);
        db.update("""
          update case_round set closed_at=clock_timestamp(),conclusion='Synthetic QA',public_summary='Synthetic QA'
          where id=(select c.current_round_id from clinical_case c join case_incident i on i.case_id=c.id where i.incident_id=?::uuid)
          """,secondId);

        // Real scheduled inspections. Move only their due timestamps in this isolated
        // fixture to cover timely-completed and overdue without waiting for clocks.
        c.token=f.owner();c.epoch=2;c.version=1;
        var create=new HashMap<String,Object>(Map.of("name","Synthetic check","cadenceDays",0,
            "deadlineMinutes",30,"memberId",f.workerId(),"batchId",f.batch(),"penId",f.pen(),"checklist",List.of("check")));
        String firstPlan=c.post(path+"/inspection-plans",create).asText();dispatch.tick();
        var tasks=c.send("GET",path+"/inspection-tasks",null,200);
        String taskId=tasks.get(0).path("id").asText(),task=path+"/inspection-tasks/"+taskId;
        c.token=f.worker();c.version=1;c.post(task+"/start",Map.of());c.version=2;
        c.post(task+"/submit",Map.of("clientEventId",UUID.randomUUID(),"observedAt",OffsetDateTime.now().toString(),
            "observedCount",10,"answers",List.of("NORMAL"),"outcome","NORMAL"));
        db.update("update work_item set due_at=closed_at where kind='INSPECTION' and source_id=?::uuid",taskId);
        c.token=f.owner();c.version=1;create.put("name","Synthetic overdue");
        String secondPlan=c.post(path+"/inspection-plans",create).asText();dispatch.tick();
        db.update("""
          update work_item set due_at=clock_timestamp()-interval '1 minute'
          where kind='INSPECTION' and source_id in(select id from inspection_task where plan_id=?::uuid)
          """,secondPlan);

        // Actual prevention workflow; shift the test target's due time into the window
        // only after a recorded partial execution to exercise the elapsed-date metric.
        var now=OffsetDateTime.now();String plans=path+"/prevention-plans",targets=path+"/prevention-targets";
        c.token=f.vet();c.version=1;
        String plan=c.post(plans,Map.of("title","Synthetic prevention","batchId",f.batch(),"code","QA01",
            "windowStart",now.minusHours(1).toString(),"windowEnd",now.plusHours(3).toString(),
            "reviewRequired","Synthetic only","medicated",false,
            "targets",List.of(Map.of("penId",f.pen(),"locationVersion",1,"count",12)))).asText();
        c.post(plans+"/"+plan+"/confirm",Map.of());
        String targetId=c.send("GET",targets,null,200).at("/0/id").asText(),target=targets+"/"+targetId;
        c.token=f.owner();c.version=2;c.post(target+"/assign",Map.of("memberId",f.workerId()));
        c.token=f.worker();c.version=3;
        c.post(target+"/feedback",Map.of("completed",5,"occurredAt",OffsetDateTime.now().toString(),"reason","Synthetic partial"));
        db.update("update prevention_target set window_end=clock_timestamp()-interval '1 minute' where id=?::uuid",targetId);

        // Real lot receipts with separate units; one expiry warning, one elapsed expiry,
        // one missing expiry and one empty ledger lot, without inferred prescription stock.
        UUID medicine=c.inventoryMedicine(f);c.token=f.owner();c.version=1;
        String lots=path+"/medicine-stock/lots";LocalDate today=LocalDate.now(ZoneId.of("Asia/Shanghai"));
        c.post(lots,Map.of("medicineRevisionId",medicine,"lotNo","QA-NEAR","unit","mL","quantity","10.500","expiresOn",today.plusDays(10),"reason","Synthetic receipt"));
        c.post(lots,Map.of("medicineRevisionId",medicine,"lotNo","QA-OLD","unit","g","quantity","2.000","expiresOn",today.minusDays(1),"reason","Synthetic receipt"));
        c.post(lots,Map.of("medicineRevisionId",medicine,"lotNo","QA-UNKNOWN","unit","mL","quantity","3.000","reason","Synthetic receipt"));
        String emptyLot=c.post(lots,Map.of("medicineRevisionId",medicine,"lotNo","QA-EMPTY","unit","g","quantity","1.000","reason","Synthetic receipt")).asText();
        c.post(lots+"/"+emptyLot+"/events",Map.of("kind","ISSUE","quantity","1","reason","Synthetic issue"));

        var q=c.send("GET",screen+"?days=7",null,200);
        assertThat(Instant.parse(q.path("asOf").asText())).isBeforeOrEqualTo(Instant.now().plusSeconds(1));
        assertThat(q.path("trend").size()).isEqualTo(7);
        assertThat(q.at("/stock/stockCount").asLong()).isEqualTo(30);
        assertThat(q.at("/stock/unrecordedPenCount").asInt()).isOne();
        // The immersive view receives the exact authorized 03 pen states in the
        // same snapshot; totals remain additive and stable, including no data vs zero.
        var smart=c.send("GET",path+"/smart-farm",null,200);
        Map<String,JsonNode> realPens=new HashMap<>();
        for(var house:smart.path("houses"))for(var pen:house.path("pens"))
            realPens.put(pen.path("id").asText(),pen);
        int seen=0,unknown=0;
        for(var house:q.at("/stock/houses")){
            assertThat(house.path("status").asText()).isEqualTo("ENABLED");
            long sum=0;int alarms=0;
            for(var pen:house.path("pens")){
                var actual=realPens.get(pen.path("id").asText());
                assertThat(actual).isNotNull();
                for(var field:List.of("id","code","name","status","stockCount","stockState","activeIncidentCount"))
                    assertThat(pen.path(field)).as(field).isEqualTo(actual.path(field));
                sum+=pen.path("stockCount").asLong();alarms+=pen.path("activeIncidentCount").asInt();
                if("NOT_RECORDED".equals(pen.path("stockState").asText()))unknown++;
                seen++;
            }
            assertThat(sum).isEqualTo(house.path("stockCount").asLong());
            assertThat(alarms).isEqualTo(house.path("activeIncidentCount").asInt());
            assertThat(house.path("pens").size()).isEqualTo(house.path("penCount").asInt());
        }
        assertThat(seen).isEqualTo(3);assertThat(unknown).isOne();
        assertThat(q.at("/health/activeIncidentCount").asInt()).isEqualTo(3);
        assertThat(q.at("/health/highPriorityCount").asInt()).isEqualTo(3);
        assertThat(q.at("/health/unknownAffectedCount").asInt()).isEqualTo(3);
        assertThat(q.at("/health/reportedInPeriod").asInt()).isEqualTo(4);
        assertThat(q.at("/health/closedInPeriod").asInt()).isOne();
        assertThat(q.at("/inspection/due").asInt()).isEqualTo(2);
        assertThat(q.at("/inspection/done").asInt()).isOne();
        assertThat(q.at("/inspection/timely").asInt()).isOne();
        assertThat(q.at("/inspection/overdue").asInt()).isOne();
        assertThat(q.at("/inspection/completionRate").decimalValue()).isEqualByComparingTo("50.00");
        assertThat(q.at("/prevention/activePlans").asInt()).isOne();
        assertThat(q.at("/prevention/activeTargets").asInt()).isOne();
        assertThat(q.at("/prevention/overdueTargets").asInt()).isOne();
        assertThat(q.at("/prevention/dueTargets").asInt()).isOne();
        assertThat(q.at("/prevention/targetCount").asLong()).isEqualTo(12);
        assertThat(q.at("/prevention/completedCount").asLong()).isEqualTo(5);
        assertThat(q.at("/prevention/completionRate").decimalValue()).isEqualByComparingTo("41.67");
        assertThat(q.at("/cases/openCount").asInt()).isOne();
        assertThat(q.at("/cases/openedInPeriod").asInt()).isEqualTo(2);
        assertThat(q.at("/cases/closedInPeriod").asInt()).isOne();
        assertThat(q.at("/medicine/lotCount").asInt()).isEqualTo(4);
        assertThat(q.at("/medicine/inStockLotCount").asInt()).isEqualTo(3);
        assertThat(q.at("/medicine/emptyLotCount").asInt()).isOne();
        assertThat(q.at("/medicine/expiredLotCount").asInt()).isOne();
        assertThat(q.at("/medicine/expiringLotCount").asInt()).isOne();
        assertThat(q.at("/medicine/unknownExpiryLotCount").asInt()).isOne();
        assertThat(q.at("/medicine/movementsInPeriod").asInt()).isEqualTo(5);
        assertThat(q.at("/medicine/byUnit").size()).isEqualTo(2);
        var units=new HashMap<String,JsonNode>(); for(var u:q.at("/medicine/byUnit"))units.put(u.path("unit").asText(),u);
        assertThat(units.get("mL").path("balance").decimalValue()).isEqualByComparingTo("13.500");
        assertThat(units.get("g").path("balance").decimalValue()).isEqualByComparingTo("2.000");
        long executed=0;for(var point:q.path("trend"))executed+=point.path("preventionExecutedCount").asLong();
        assertThat(executed).isEqualTo(5);
        assertThat(q.toString()).doesNotContain("description","reporter","conclusion","actor","Synthetic closed");
        assertThat(c.send("GET",screen+"?days=30",null,200).path("trend").size()).isEqualTo(30);
        var raw=mvc.perform(get("/api/v1"+screen).header("Authorization","Bearer "+f.owner())
            .header("X-Context-Version",2)).andReturn().getResponse();
        assertThat(raw.getStatus()).isEqualTo(200);assertThat(raw.getHeader("Cache-Control")).contains("no-store");
        c.token=f.worker();c.send("GET",screen,null,403);c.token=f.vet();c.send("GET",screen,null,403);
        c.token=f.owner();c.epoch=999;c.send("GET",screen,null,409);c.epoch=2;
        c.send("GET","/farms/"+UUID.randomUUID()+"/digital-screen",null,404);
        c.token="";c.send("GET",screen,null,401);
        c.sign("admin");c.send("GET",screen,null,404);
        c.token=f.owner();c.epoch=2;
        db.update("update farm set status='FROZEN' where id=?::uuid",f.farm());
        try{c.send("GET",screen,null,404);}finally{db.update("update farm set status='ACTIVE' where id=?::uuid",f.farm());}
        System.out.println("DIGITAL_SCREEN_FIXTURE "+f.farm()+" "+("owner"+c.suffix));
    }
}
