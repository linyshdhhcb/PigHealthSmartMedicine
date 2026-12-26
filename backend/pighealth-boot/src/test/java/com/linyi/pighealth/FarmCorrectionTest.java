package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties="jdocindex.directory=target/correction-test-index")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="PIGHEALTH_DB_TEST",matches="true")
class FarmCorrectionTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;

    @Test void managerCorrectsFactsAndOnlyOwnerVetCanWithdrawCaseLink() throws Exception {
        assertThat(db.queryForObject("select current_database()",String.class)).startsWith("muzhi_qa_");
        var c = new FarmAccessTest();
        c.mvc=mvc; c.db=db; c.json=json;
        var f=c.fieldSetup();
        c.token=f.owner();
        String animals=f.path()+"/animals", root=f.path()+"/corrections/";
        var tag = c.post(animals, Map.of("earTag","QA-01","penId",f.pen(),"batchId",f.batch(),"locationVersion",1)).asText();
        String animal = animals+"/"+tag;
        var first=c.send("GET",animal,null,200);
        c.version=first.path("rowVersion").asInt();
        var weigh=c.post(animal+"/weights",Map.of("assignmentId",first.path("assignmentId").asText(),"kg",12)).asText();
        var weight=root+"WEIGHT/"+weigh;
        var correction=Map.of("replacement","13.25","reason","synthetic error");
        c.token=f.worker();
        c.send("GET",weight,null,403);
        c.send("POST",weight,correction,403);
        c.token=f.owner();
        c.send("GET",root+"TAG/"+UUID.randomUUID(),null,404);
        c.send("POST",weight,Map.of("replacement","0","reason","synthetic error"),422);
        c.key=UUID.randomUUID().toString();
        var receipt=c.post(weight,correction);
        assertThat(c.post(weight,correction)).isEqualTo(receipt);
        c.key=null;
        c.send("POST",weight,correction,412);
        assertThat(c.send("GET",animal,null,200).at("/weights/0/kg").asDouble()).isEqualTo(13.25);
        assertThat(c.send("GET",weight,null,200).path("history").size()).isOne();
        assertThat(db.queryForObject("select kg from animal_weight where id=?::uuid",Double.class,weigh)).isEqualTo(12.0);
        c.version++;
        c.post(root+"TAG/"+tag,Map.of("replacement","QA-02","reason","synthetic typo"));
        assertThat(c.send("GET",animal,null,200).path("earTag").asText()).isEqualTo("QA-02");
        var incident=c.claim(f);
        c.post(incident+"/open-case",Map.of("reason","synthetic link"));
        var current=c.send("GET",animal,null,200);
        var candidate=current.at("/candidates/0");
        c.version=current.path("rowVersion").asInt();
        String link=c.post(animal+"/cases",Map.of("caseId",candidate.path("caseId").asText(),
                "incidentId",candidate.path("incidentId").asText())).asText();
        var request=Map.of("replacement","VOID","reason","synthetic wrong link");
        c.version++;
        c.token=f.owner();
        c.send("POST",root+"CASE/"+link,request,404);
        c.token=f.vet();
        c.post(root+"CASE/"+link,request);
        assertThat(c.send("GET",animal,null,200).at("/cases/0/voided").asBoolean()).isTrue();
        String casePath=f.path()+"/cases/"+candidate.path("caseId").asText();
        assertThat(c.send("GET",casePath,null,200).path("animals").size()).isZero();
        c.version++;
        c.post(root+"CASE/"+link,Map.of("replacement","LINKED","reason","synthetic verification"));
        assertThat(c.send("GET",casePath,null,200).path("animals").size()).isOne();
        c.token=f.owner();
        for (var path : java.util.List.of(root+"HOUSE/"+f.house(),root+"PEN/"+f.pen())) {
            c.version=c.send("GET",path,null,200).path("rowVersion").asInt();
            c.send("POST",path,Map.of("replacement","QA","reason",""),422);
            c.post(path,Map.of("replacement","QA corrected","reason","synthetic typo"));
            var updated=c.send("GET",path,null,200);
            assertThat(updated.path("currentValue").asText()).isEqualTo("QA corrected");
            assertThat(updated.path("history").size()).isOne();
        }
    }
}
