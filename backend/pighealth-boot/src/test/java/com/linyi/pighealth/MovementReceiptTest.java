package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;

import com.linyi.pighealth.farm.dto.FarmRequests.Movement;
import com.linyi.pighealth.farm.dto.FarmRequests.Position;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MovementReceiptTest {
    @Test void preservesLegacyRequestIdentityAndIncludesNewFacts() {
        var batch = UUID.randomUUID();
        var pen = UUID.randomUUID();
        var source = new Position(batch, pen, 8);
        var animal = UUID.randomUUID();
        String legacy = "Movement[source=Position[batchId=" + batch + ", penId=" + pen
                + ", version=8], target=null, count=1, reason=synthetic";
        assertThat(new Movement(source,null,1,"synthetic",null,null,null).receiptInput()).isEqualTo(legacy+"]");
        assertThat(new Movement(source,null,1,"synthetic",List.of(),null,null).receiptInput()).isEqualTo(legacy+"]");
        var tagged = new Movement(source,null,1,"synthetic",List.of(animal),null,null);
        assertThat(tagged.receiptInput()).isEqualTo(legacy+", animalIds=["+animal+"]]");
        var when = OffsetDateTime.parse("2026-10-01T00:00:00Z");
        var sale = new Movement(source,null,1,"synthetic",List.of(animal),when,"SALE");
        var other = new Movement(source,null,1,"synthetic",List.of(animal),when,"OTHER");
        var later = new Movement(source,null,1,"synthetic",List.of(animal),when.plusMinutes(1),"SALE");
        assertThat(sale.receiptInput().toString()).isNotIn(tagged.receiptInput().toString(),
                other.receiptInput().toString(), later.receiptInput().toString());
    }
}
