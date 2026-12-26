package com.linyi.pighealth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.linyi.pighealth.system.controller.IdentityController;
import com.linyi.pighealth.system.dto.IdentityRequests.Registration;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.mapper.IdentityServiceMapper;
import com.linyi.pighealth.system.security.Access;
import com.linyi.pighealth.system.security.WebSessionCookie;
import com.linyi.pighealth.system.service.IdentityService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class RegistrationGuardTest {
    @Test
    void sameOriginAndSharedLoginThrottleApplyBeforePasswordWork() {
        var service = mock(IdentityService.class);
        var controller = new IdentityController(service, null, null, new WebSessionCookie(""));
        var input = new Registration("visitor", UUID.randomUUID().toString());
        assertThat(input.toString()).isEqualTo("Registration[redacted]");
        var req = new MockHttpServletRequest("POST", "/api/v1/auth/registrations");
        assertThatThrownBy(() -> controller.register(input, req)).hasMessage("WEB_REQUEST_REQUIRED");
        req.addHeader(WebSessionCookie.MARKER, "1");
        req.addHeader("Origin", "https://unrelated.example");
        assertThatThrownBy(() -> controller.register(input, req)).hasMessage("WEB_ORIGIN_INVALID");
        verifyNoInteractions(service);

        req.removeHeader("Origin");
        req.addHeader("Origin", "http://localhost");
        // At most one minute boundary can occur during these mock calls.
        assertThatThrownBy(() -> {
            for (int i = 0; i < 51; i++) controller.register(input, req);
        }).isInstanceOf(ApiError.class).hasMessage("RATE_LIMITED");
        verify(service, atLeast(25)).register(input.login(), input.password());
    }

    @Test
    void rejectsInvalidInputsBeforeCallingPersistenceAndDoesNotExposeTheReasonForConflict() {
        var mapper = mock(IdentityServiceMapper.class);
        var access = mock(Access.class);
        var identity = new IdentityService(mapper, access);
        var password = UUID.randomUUID().toString();
        assertThatThrownBy(() -> identity.register("x!", password)).hasMessage("INVALID_LOGIN");
        assertThatThrownBy(() -> identity.register("visitor", "short")).hasMessage("INVALID_PASSWORD");
        assertThatThrownBy(() -> identity.register("visitor", "文".repeat(25))).hasMessage("INVALID_PASSWORD");
        verifyNoInteractions(mapper, access);
        var trace = UUID.randomUUID();
        when(access.trace()).thenReturn(trace);
        assertThatThrownBy(() -> identity.register(" Visitor ", password))
                .isInstanceOf(ApiError.class).hasMessage("REGISTRATION_UNAVAILABLE");
        verify(mapper).registerAccount(eq("visitor"), argThat(value -> value.startsWith("$2") && !value.contains(password)), eq(trace));
        verifyNoMoreInteractions(mapper);
    }
}
