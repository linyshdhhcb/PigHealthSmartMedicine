package com.linyi.pighealth.knowledge;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.linyi.pighealth.knowledge.dto.DocumentReviewRequests.Assignment;
import com.linyi.pighealth.knowledge.mapper.DocumentReviewsMapper;
import com.linyi.pighealth.knowledge.service.DocumentReviews;
import com.linyi.pighealth.knowledge.service.KnowledgeService;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class KnowledgeRenewalTest {
    enum Scenario { EXPIRED, CURRENT, NO_DATE, PAST_DATE, WITHDRAWN, SELF, STALE, FOREIGN }

    @ParameterizedTest
    @EnumSource(Scenario.class)
    void onlyAuthorizedExpiredDocumentCanBeSubmittedForRenewal(Scenario scenario) {
        var farm = UUID.randomUUID();
        var revision = UUID.randomUUID();
        var owner = new Access.User(UUID.randomUUID(), UUID.randomUUID(), "owner", false, farm, 1L, null);
        var access = mock(Access.class);
        var mapper = mock(DocumentReviewsMapper.class);
        var library = mock(KnowledgeService.class);
        when(library.manager(farm, true)).thenReturn(owner);
        when(access.command(eq(owner),eq(farm),any(),isNull(),any()))
                .thenAnswer(call -> call.<Supplier<UUID>>getArgument(4).get());
        when(access.version()).thenReturn(scenario == Scenario.STALE ? 1L : 2L);
        var today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        var request = new Assignment(scenario == Scenario.SELF ? owner.id() : UUID.randomUUID(),
                OffsetDateTime.now().plusDays(1), scenario == Scenario.NO_DATE ? null :
                scenario == Scenario.PAST_DATE ? today.minusDays(1) : today.plusDays(3));
        if (scenario != Scenario.FOREIGN)
            when(mapper.lockRenewalSource(farm,revision)).thenReturn(List.of(UUID.randomUUID()));
        when(mapper.lockReviewRevision(farm,revision)).thenReturn(List.of(Map.of(
                "row_version",2L,"expired",scenario != Scenario.CURRENT,
                "status",scenario == Scenario.WITHDRAWN ? "WITHDRAWN" : "PUBLISHED",
                "submitted_by",UUID.randomUUID(),"audience","ALL","report_digest","r","manifest_digest","m")));
        var grant = UUID.randomUUID();
        when(mapper.findReviewerGrant(request.reviewerId(),farm)).thenReturn(List.of(Map.of("grant_id",grant)));
        var reviews = new DocumentReviews(mapper,library,null,access);
        if (scenario == Scenario.EXPIRED) {
            reviews.assign(farm,revision,request);
            verify(mapper).retireExpired(revision);
            verify(mapper).insertAssignment(farm,revision,request.reviewerId(),grant,owner.id(),request.expiresAt(),
                    request.renewalUntil(),"ALL","r","m");
            verify(mapper).markInReview(revision);
            verify(mapper,never()).setRevisionStatus(any(),any(),any());
        } else {
            assertThatThrownBy(() -> reviews.assign(farm,revision,request)).isInstanceOf(ApiError.class);
            verify(mapper,never()).retireExpired(any());
            verify(mapper,never()).cancelPriorWork(any());
            verify(mapper,never()).markInReview(any());
            verify(mapper,never()).insertAssignment(any(),any(),any(),any(),any(),any(),any(),any(),any(),any());
        }
    }
}
