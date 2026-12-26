package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.linyi.pighealth.clinical.dto.CaseRequests.Adoption;
import com.linyi.pighealth.clinical.mapper.CaseServiceMapper;
import com.linyi.pighealth.clinical.service.CaseService;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AdoptionEvidenceTest {
    enum State { CURRENT, FACTS_ONLY, EXPIRED, EXPIRED_AT_WRITE }

    @ParameterizedTest
    @EnumSource(State.class)
    void onlyCurrentEvidenceCanBeAddedToANewDraft(State state) {
        var mapper = mock(CaseServiceMapper.class);
        var access = mock(Access.class);
        var service = new CaseService(mapper, access);
        UUID farm = UUID.randomUUID(), id = UUID.randomUUID(), round = UUID.randomUUID();
        UUID note = UUID.randomUUID(), message = UUID.randomUUID(), result = UUID.randomUUID();
        var user = new Access.User(UUID.randomUUID(), UUID.randomUUID(), "fixture", false, farm, 2L, null);
        var selected = state == State.FACTS_ONLY ? List.of("D1") : List.of("D1", "K1");
        var input = new Adoption(message, selected, "checked [D1]", true);
        when(access.farm(farm, true)).thenReturn(new Access.Scope(user, farm, false, List.of()));
        when(access.command(eq(user), eq(farm), eq(input), isNull(), any()))
                .thenAnswer(c -> c.<Supplier<UUID>>getArgument(4).get());
        when(access.version()).thenReturn(3L);
        when(mapper.findCaseForAdoption(user.id(), farm, id)).thenReturn(
                List.of(Map.of("owner", true, "roundId", round, "phase", "OPEN")));
        when(mapper.findAdoptableSource(message, id, round, user.id(), farm))
                .thenReturn(List.of(Map.of("case_version", 3L)));
        when(mapper.countCitations(message)).thenReturn(state == State.FACTS_ONLY ? 0 : 1);
        when(mapper.findVisibleCitations(user.sessionId(), user.id(), farm, 2L, message))
                .thenReturn(state == State.EXPIRED || state == State.FACTS_ONLY ? List.of() : List.of("K1"));
        when(mapper.bumpCaseVersion(id, 3L)).thenReturn(1);
        when(mapper.insertAiNote(farm, id, round, user.id(), input.editedText())).thenReturn(note);
        when(mapper.insertAdoption(farm, id, round, note, message, selected.toArray(String[]::new), user.id()))
                .thenReturn(state == State.EXPIRED_AT_WRITE ? null : result);

        if (state == State.EXPIRED || state == State.EXPIRED_AT_WRITE) {
            assertThatThrownBy(() -> service.adopt(farm, id, input))
                    .isInstanceOf(ApiError.class).hasMessage("EVIDENCE_CHANGED");
            if (state == State.EXPIRED) {
                verify(mapper, never()).bumpCaseVersion(any(), any());
                verify(mapper, never()).insertAiNote(any(), any(), any(), any(), any());
            }
        } else {
            assertThat(service.adopt(farm, id, input)).isEqualTo(result);
        }
    }
}
