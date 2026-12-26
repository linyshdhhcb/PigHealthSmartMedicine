package com.linyi.pighealth;

import com.fasterxml.jackson.databind.*;
import com.linyi.pighealth.system.integration.WechatSender;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class WechatSenderTest {
    @Test void fixedPayloadAndAmbiguousResults() {
        var json=new ObjectMapper();
        class Stub extends WechatSender {
            int tokens,requests;
            Stub() {super("synthetic","test","template","thing1",json);}
            protected JsonNode post(String path,Object body) throws Exception {
                if ("stable_token".equals(path)) {
                    tokens++;
                    return json.createObjectNode().put("access_token","synthetic-token").put("expires_in",7200);
                }
                assertThat(path).isEqualTo("message/subscribe/send?access_token=synthetic-token");
                JsonNode sent=json.valueToTree(body);
                assertThat(sent.size()).isEqualTo(4);
                assertThat(sent.path("page").asText()).isEqualTo("pages/index/index?entry=todo");
                assertThat(sent.at("/data/thing1/value").isTextual()).isTrue();
                if (++requests==3) throw new java.net.http.HttpTimeoutException("fixture");
                return json.createObjectNode().put("errcode",requests==1?0:43101);
            }
        }
        var sender=new Stub();
        assertThat(sender.send("qa")).isEqualTo("ACCEPTED");
        assertThat(sender.send("qa")).isEqualTo("REJECTED");
        assertThat(sender.send("qa")).isEqualTo("UNKNOWN");
        assertThat(sender.tokens).isOne();
        assertThat(new WechatSender("","","","",json).enabled()).isFalse();
    }
}
