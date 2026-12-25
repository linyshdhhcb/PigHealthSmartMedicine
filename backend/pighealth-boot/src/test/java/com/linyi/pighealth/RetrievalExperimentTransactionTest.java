package com.linyi.pighealth;

import com.linyi.pighealth.ai.service.RetrievalExperimentService;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RetrievalExperimentTransactionTest {
    @Test
    void authorizationHasItsOwnTransactionOutsideTransactionalTestFixtures() throws Exception {
        // Access requires an existing transaction; farm reads take a membership/farm lock.
        // A transaction on an integration test can hide a missing HTTP service boundary.
        for (var method : new String[]{"list", "labels"}) {
            var boundary = RetrievalExperimentService.class
                .getMethod(method, UUID.class).getAnnotation(Transactional.class);
            assertThat(boundary).isNotNull();
            assertThat(boundary.readOnly()).isFalse();
        }
        var detail = RetrievalExperimentService.class
            .getMethod("detail", UUID.class, UUID.class).getAnnotation(Transactional.class);
        assertThat(detail).isNotNull();
        assertThat(detail.readOnly()).isFalse();
    }
}
