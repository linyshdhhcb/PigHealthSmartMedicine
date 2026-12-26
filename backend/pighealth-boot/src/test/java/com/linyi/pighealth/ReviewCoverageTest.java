package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.linyi.pighealth.clinical.mapper.PrescriptionServiceMapper;
import com.linyi.pighealth.clinical.service.PrescriptionService;
import com.linyi.pighealth.clinical.vo.ReviewCoverage;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReviewCoverageTest {
    private final UUID farm = UUID.randomUUID();
    private final Access access = mock(Access.class);
    private final Access.User user = mock(Access.User.class);
    private final PrescriptionServiceMapper mapper = mock(PrescriptionServiceMapper.class);
    private final PrescriptionService service = new PrescriptionService(access, mapper, null);

    @Test void onlyWebManagerMayReadFarmCoverage() {
        when(access.farm(farm, false)).thenReturn(new Access.Scope(user, farm, true, List.of()));
        var signal = new ReviewCoverage("A", "1", 2, false);
        when(mapper.reviewCoverage(farm)).thenReturn(List.of(signal));
        assertThat(service.reviewCoverage(farm)).containsExactly(signal);
        verify(access).requireWeb(user);
        verify(mapper).reviewCoverage(farm);
        verifyNoMoreInteractions(mapper);
    }

    @Test void ordinaryMemberInvalidSessionAndOtherFarmCannotReadCounts() {
        when(access.farm(farm, false)).thenReturn(new Access.Scope(user, farm, false, List.of()));
        assertThatThrownBy(() -> service.reviewCoverage(farm)).isInstanceOf(ApiError.class);
        var other = UUID.randomUUID();
        when(access.farm(other, false)).thenThrow(new ApiError(404, "NOT_FOUND"));
        assertThatThrownBy(() -> service.reviewCoverage(other)).isInstanceOf(ApiError.class);
        when(access.farm(farm, false)).thenReturn(new Access.Scope(user, farm, true, List.of()));
        doThrow(new ApiError(403, "WEB_REQUIRED")).when(access).requireWeb(user);
        assertThatThrownBy(() -> service.reviewCoverage(farm)).isInstanceOf(ApiError.class);
        verifyNoInteractions(mapper);
    }
}
