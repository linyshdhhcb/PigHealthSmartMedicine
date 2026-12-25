package com.linyi.pighealth;

import com.linyi.pighealth.clinical.dto.PrescriptionRequests.*;
import com.linyi.pighealth.medicine.dto.PrescriptionStockRequests.Consumption;
import static org.assertj.core.api.Assertions.assertThat;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;
import org.junit.jupiter.api.Test;

class PrescriptionStockReceiptCompatibilityTest {
    @Test void legacyDigestInputDoesNotChangeAndNewConsumptionIsBound() {
        UUID medicine=UUID.randomUUID(),lot=UUID.randomUUID();
        OffsetDateTime at=OffsetDateTime.parse("2026-12-25T10:00:00Z");
        var legacyNoLots=new Change(null,"old reason",at,true,true,null,null,null);
        assertThat(legacyNoLots.commandInput().toString()).isEqualTo(new Action(null,"old reason",at,true,true).toString());
        var observed=List.of(new Lot(medicine,"QA-001"));
        var old=new Change(null,"old reason",at,true,true,observed,null,null);
        String prior="Change[reviewerMemberId=null, reason=old reason, occurredAt="+at
            +", targetChecked=true, restrictionsChecked=true, lots=[Lot[medicineRevisionId="+medicine+", lotNo=UUEtMDAx]]]";
        assertThat(old.commandInput().toString()).isEqualTo(prior);
        var linked=new Change(null,"old reason",at,true,true,observed,List.of(new Consumption(medicine,lot,new BigDecimal("1.25"),"mL",1L)),null);
        assertThat(linked.commandInput().toString()).contains(lot.toString(),"1.25").isNotEqualTo(prior);
        var explicit=new Change(null,"old reason",at,true,true,observed,null,"legacy explanation");
        assertThat(explicit.commandInput().toString()).isNotEqualTo(prior);
    }
}
