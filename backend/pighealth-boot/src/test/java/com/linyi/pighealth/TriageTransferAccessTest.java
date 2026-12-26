package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.linyi.pighealth.clinical.dto.TriageRequests.Decision;
import com.linyi.pighealth.clinical.mapper.TriageServiceMapper;
import com.linyi.pighealth.clinical.service.impl.TriageServiceImpl;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.mapper.AccessMapper;
import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.security.WebSessionCookie;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class TriageTransferAccessTest {
    private final UUID farm = UUID.randomUUID(), pen = UUID.randomUUID(), work = UUID.randomUUID();
    private final UUID incident = UUID.randomUUID(), key = UUID.randomUUID(), trace = UUID.randomUUID();
    private final List<UUID> vets = List.of(UUID.randomUUID(), UUID.randomUUID());
    private final AccessMapper identities = mock(AccessMapper.class);
    private final TriageServiceMapper triage = mock(TriageServiceMapper.class);
    private final Decision transfer = new Decision("shift", null, null, null, null);

    private TriageServiceImpl service(UUID actor, String action, String stage, UUID assignee) {
        var request = new MockHttpServletRequest("POST", "/api/v1/farms/" + farm + "/incidents/" + incident + "/" + action);
        String session = Access.secret();
        request.setAttribute("requestId", trace);
        request.addHeader("Authorization", "Bearer " + session);
        request.addHeader("X-Context-Version", "2");
        request.addHeader("Idempotency-Key", key.toString());
        request.addHeader("If-Match", "\"7\"");
        when(identities.findSession(Access.digest(session), false)).thenReturn(List.of(Map.of(
                "account_id", actor, "session_id", UUID.randomUUID(), "login_norm", "fixture",
                "admin", false, "active_space_id", farm, "context_epoch", 2L,
                "expires_at", Instant.now().plusSeconds(60))));
        when(identities.lockActiveFarm(farm, true)).thenReturn(List.of(farm));
        when(identities.findGrants(farm, actor)).thenReturn(List.of(Map.of("role", "VET", "pen_id", pen)));
        when(triage.lockIncidentWork(farm, incident)).thenReturn(List.of(work));
        var row = new HashMap<String, Object>(Map.of("pen_id", pen, "work_id", work,
                "row_version", 7L, "progress", stage, "reporter", UUID.randomUUID()));
        if (assignee == null) row.put("queue", "VET");
        else row.put("assignee", assignee);
        when(triage.findTriageSource(farm, incident)).thenReturn(List.of(row));
        // Both on-call vets qualify in the shared queue. Assignment narrows visibility to the owner.
        if (assignee == null || assignee.equals(actor))
            when(triage.findTriageActor(farm, incident, actor)).thenReturn(List.of(incident));
        return new TriageServiceImpl(new Access(identities, request, new WebSessionCookie("")), triage);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void neitherOnCallVetCanReturnTheSharedQueueToManagement(int index) {
        var service = service(vets.get(index), "transfer", "WAITING", null);
        assertTransferDenied(service, "ACTION_FORBIDDEN");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void eitherOnCallVetCanStillClaimTheSharedItem(int index) {
        var actor = vets.get(index);
        var service = service(actor, "claim", "WAITING", null);
        assertThat(service.apply(farm, incident, "claim", new Decision(null, null, null, null, null)))
                .isEqualTo(incident);
        verify(triage).transitionIncident("IN_TRIAGE", null, null, true, false, incident);
        verify(triage).routeWork("OPEN", false, actor, null, 1, work);
        verify(triage).insertEvent(farm, incident, actor, "CLAIM", null, null);
    }

    @Test
    void previousCandidateCannotTransferAfterAssignmentToAnotherVet() {
        var service = service(vets.getLast(), "transfer", "WAITING", vets.getFirst());
        assertTransferDenied(service, "NOT_FOUND");
    }

    @ParameterizedTest
    @ValueSource(strings = {"WAITING", "IN_TRIAGE", "NEEDS_INFO", "REVIEW"})
    void assignedVetCanTransferOnceWithoutRecordingANewClaim(String stage) {
        var actor = vets.getFirst();
        var service = service(actor, "transfer", stage, actor);
        assertThat(service.apply(farm, incident, "transfer", transfer)).isEqualTo(incident);
        verify(triage).transitionIncident("WAITING", null, null, false, false, incident);
        verify(triage).cancelInfoWork(incident);
        verify(triage).routeWork("OPEN", false, null, "MANAGER", 1, work);
        verify(triage).insertEvent(farm, incident, actor, "TRANSFER", "shift", null);
        verify(identities).insertReceipt(eq(actor), eq(key), anyString(), eq(incident), eq(farm));
        verify(identities).insertAudit(eq(actor), eq(farm), anyString(), eq(incident), isNull(), eq(trace));
    }

    private void assertTransferDenied(TriageServiceImpl service, String code) {
        assertThatThrownBy(() -> service.apply(farm, incident, "transfer", transfer))
                .isInstanceOf(ApiError.class).hasMessage(code);
        verify(triage, never()).transitionIncident(any(), any(), any(), anyBoolean(), anyBoolean(), any());
        verify(triage, never()).cancelInfoWork(any());
        verify(triage, never()).routeWork(any(), anyBoolean(), any(), any(), anyInt(), any());
        verify(triage, never()).insertEvent(any(), any(), any(), any(), any(), any());
        verify(identities, never()).insertReceipt(any(), any(), any(), any(), any());
        verify(identities, never()).insertAudit(any(), any(), any(), any(), any(), any());
    }
}
