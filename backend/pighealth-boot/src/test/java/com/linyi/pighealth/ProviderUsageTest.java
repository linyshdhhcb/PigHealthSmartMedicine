package com.linyi.pighealth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.service.ProviderUsage;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ProviderUsageTest {
    @Test void billsOnlyVerifiedCountsAndMatchingProfile() throws Exception {
        var id = UUID.randomUUID();
        var json = new ObjectMapper().readTree("""
                {"usage":{"prompt_tokens":101,"completion_tokens":3,"total_tokens":104}}
                """);
        var rates = id + ":0.12:2.5";
        assertThat(ProviderUsage.read(json,"CHAT",id,rates).cost()).isEqualByComparingTo("0.00001962");
        assertThat(ProviderUsage.read(json,"CHAT",UUID.randomUUID(),rates).cost()).isNull();
        assertThat(ProviderUsage.read(json,"CHAT",id,rates+";"+rates).cost()).isNull();
        var usage = (com.fasterxml.jackson.databind.node.ObjectNode) json.path("usage");
        usage.put("total_tokens",105);
        assertThat(ProviderUsage.read(json,"CHAT",id,rates).cost()).isNull();
        usage.remove("total_tokens");
        usage.remove("completion_tokens");
        assertThat(ProviderUsage.read(json,"CHAT",id,rates).cost()).isNull();
        assertThat(ProviderUsage.read(json,"EMBEDDING",id,rates).cost()).isEqualByComparingTo("0.00001212");
        usage.put("prompt_tokens",-1);
        assertThat(ProviderUsage.read(json,"EMBEDDING",id,rates).cost()).isNull();
    }
}
