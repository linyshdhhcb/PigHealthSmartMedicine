package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "jdocindex.directory=target/smart-farm-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "PIGHEALTH_DB_TEST", matches = "true")
class SmartFarmSnapshotTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    private JsonNode pen(JsonNode snapshot, String id) {
        for (var h : snapshot.path("houses"))
            for (var p : h.path("pens")) if (p.path("id").asText().equals(id)) return p;
        throw new AssertionError("Missing pen " + id);
    }

    @Test
    void snapshotTracksRealLedgerAndActiveIncidentsWithScopeIsolation() throws Exception {
        assertThat(db.queryForObject("select current_database()", String.class)).startsWith("muzhi_qa_");
        var c = new FarmAccessTest();
        c.mvc = mvc; c.db = db; c.json = json;
        String fixtureSuffix = System.getenv("SMART_FARM_QA_SUFFIX");
        String fixturePassword = System.getenv("SMART_FARM_QA_PASSWORD");
        if (fixtureSuffix != null) c.suffix = fixtureSuffix;
        if (fixturePassword != null) c.password = fixturePassword;
        var f = c.fieldSetup();
        String path = f.path(), route = path + "/smart-farm";
        c.token = f.owner(); c.epoch = 2;
        String h2 = c.post(path+"/houses", Map.of("code","H2","name","Synthetic west barn")).asText();
        String p2 = c.post(path+"/pens", Map.of("code","P2","name","Synthetic transfer pen","houseId",h2)).asText();
        String p3 = c.post(path+"/pens", Map.of("code","P3","name","Synthetic unrecorded pen","houseId",h2)).asText();
        // fieldSetup has 20 animals. Ordinary stock movement records reduce it to 12;
        // a separate receive/exit records a genuine ledger zero in the destination.
        c.post(path+"/stock-events", Map.of("source",Map.of("batchId",f.batch(),"penId",f.pen(),"version",1),
            "count",8,"reason","Synthetic adjustment for test"));
        c.post(path+"/stock-events", Map.of("target",Map.of("batchId",f.batch(),"penId",p2,"version",0),
            "count",1,"reason","Synthetic receive"));
        c.post(path+"/stock-events", Map.of("source",Map.of("batchId",f.batch(),"penId",p2,"version",1),
            "count",1,"reason","Synthetic exit"));
        var before = c.send("GET",route,null,200);
        assertThat(Instant.parse(before.path("asOf").asText())).isBeforeOrEqualTo(Instant.now().plusSeconds(1));
        assertThat(before.at("/farm/id").asText()).isEqualTo(f.farm());
        assertThat(before.at("/totals/stockCount").asLong()).isEqualTo(12);
        assertThat(before.at("/totals/recordedPenCount").asInt()).isEqualTo(2);
        assertThat(before.at("/totals/unrecordedPenCount").asInt()).isOne();
        assertThat(pen(before,f.pen()).path("stockCount").asLong()).isEqualTo(12);
        assertThat(pen(before,p2).path("stockCount").asLong()).isZero();
        assertThat(pen(before,p2).path("stockState").asText()).isEqualTo("RECORDED");
        assertThat(pen(before,p3).path("stockState").asText()).isEqualTo("NOT_RECORDED");
        c.post(path+"/stock-events", Map.of("source",Map.of("batchId",f.batch(),"penId",f.pen(),"version",2),
            "target",Map.of("batchId",f.batch(),"penId",p2,"version",2),"count",3,"reason","Synthetic transfer"));
        var after = c.send("GET",route,null,200);
        assertThat(pen(after,f.pen()).path("stockCount").asLong()).isEqualTo(9);
        assertThat(pen(after,p2).path("stockCount").asLong()).isEqualTo(3);
        assertThat(after.at("/totals/stockCount").asLong()).isEqualTo(12);
        assertThat(after.at("/totals/batchCount").asInt()).isOne();
        assertThat(after.at("/totals/activeIncidentCount").asInt()).isZero();

        // Real triage workflow: one ongoing source, one closed, one duplicate.
        String active = c.claim(f);
        String activeId = active.substring(active.lastIndexOf('/')+1);
        String duplicate = c.claim(f);
        c.post(duplicate+"/link",Map.of("reason","Synthetic duplicate","targetIncidentId",activeId));
        String closed = c.claim(f);
        c.post(closed+"/close",Map.of("reason","Synthetic close","feedback","Synthetic closed"));
        c.token=f.owner(); c.epoch=2;
        var current = c.send("GET",route,null,200);
        assertThat(current.at("/totals/activeIncidentCount").asInt()).isOne();
        var match = pen(current,f.pen()).path("incidents").get(0);
        assertThat(match.path("id").asText()).isEqualTo(activeId);
        assertThat(match.path("state").asText()).isEqualTo("IN_TRIAGE");
        assertThat(match.path("countUnknown").asBoolean()).isTrue();
        assertThat(match.path("affectedCount").isNull()).isTrue();
        assertThat(match.path("batchId").asText()).isEqualTo(f.batch());
        assertThat(match.path("priority").asText()).isEqualTo("HIGH");
        assertThat(match.has("description")).isFalse();
        assertThat(match.has("reporter")).isFalse();
        assertThat(current.toString()).doesNotContain("Synthetic closed","Synthetic duplicate");
        assertThat(c.send("GET",active,null,200).path("id").asText()).isEqualTo(activeId);
        var response = mvc.perform(get("/api/v1"+route).header("Authorization","Bearer "+f.owner())
            .header("X-Context-Version",2)).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        c.token=f.worker(); c.send("GET",route,null,403);
        c.token=f.vet(); c.send("GET",route,null,403);
        c.token=f.owner(); c.epoch=999; c.send("GET",route,null,409);
        c.epoch=2;
        UUID otherFarm = db.queryForObject("insert into farm(code,name,timezone,status) values(?,?,?,?) returning id",
            UUID.class,"OTHER"+c.suffix,"Synthetic inaccessible farm","Asia/Shanghai","ACTIVE");
        assertThat(otherFarm).isNotNull();
        c.send("GET","/farms/"+otherFarm+"/smart-farm",null,404);
        c.send("GET","/farms/"+UUID.randomUUID()+"/smart-farm",null,404);
        c.token=""; c.send("GET",route,null,401);
        // Platform space without current farm is not sufficient even for an admin.
        c.sign("admin"); c.send("GET",route,null,404);
        // Freeze the synthetic farm temporarily, confirm no data returned, restore solely for browser QA.
        c.token=f.owner(); c.epoch=2;
        db.update("update farm set status='FROZEN' where id=?::uuid",f.farm());
        try { c.send("GET",route,null,404); }
        finally { db.update("update farm set status='ACTIVE' where id=?::uuid",f.farm()); }
        assertThat(c.send("GET",route,null,200).at("/totals/stockCount").asLong()).isEqualTo(12);
        System.out.println("SMART_FARM_FIXTURE "+f.farm()+" "+f.pen()+" "+p2+" "+p3+" "+activeId+" "+("owner"+c.suffix));
    }
}
