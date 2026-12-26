package com.linyi.pighealth.ai;

import static org.assertj.core.api.Assertions.*;

import com.linyi.pighealth.ai.service.ProbeRankingService;
import com.linyi.pighealth.knowledge.service.ProbeRanking.Passage;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProbeRankingServiceTest {
    @Test void compareOnSameScopeAndKeepCandidateOutOfLiveResults() {
        UUID source = UUID.randomUUID(), old = UUID.randomUUID(), candidate = UUID.randomUUID();
        var oldRow = new Passage(source,old,UUID.randomUUID(),UUID.randomUUID(),1,0,"old","old",null);
        var next = new Passage(source,candidate,UUID.randomUUID(),UUID.randomUUID(),2,0,"sample","sample",0.12);
        var other = new Passage(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),
                1,0,"different","different",0.05);
        var service = new ProbeRankingService();
        var result = service.compare("sample",source,candidate,0,UUID.randomUUID(),List.of(oldRow,next,other));
        assertThat(result.candidate().keyword()).isOne();
        assertThat(result.candidate().vector()).isEqualTo(2);
        assertThat(result.candidate().position()).isOne();
        assertThat(result.live().buildId()).isEqualTo(old);
        assertThat(result.live().position()).isNull();
        assertThat(service.compare("sample",source,candidate,0,null,List.of(next)).live()).isNull();
    }
}
