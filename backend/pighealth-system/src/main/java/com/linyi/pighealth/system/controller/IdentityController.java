package com.linyi.pighealth.system.controller;

import com.linyi.pighealth.system.dto.IdentityRequests.Context;
import com.linyi.pighealth.system.dto.IdentityRequests.Login;
import com.linyi.pighealth.system.dto.IdentityRequests.Registration;
import com.linyi.pighealth.system.dto.IdentityRequests.Reset;
import com.linyi.pighealth.system.dto.IdentityRequests.WechatLogin;

import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.integration.WechatGateway;
import com.linyi.pighealth.system.service.IdentityService;
import com.linyi.pighealth.system.service.WechatIdentity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.linyi.pighealth.system.security.WebSessionCookie;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
public class IdentityController {
    private final IdentityService identity;
    private final Map<String, Integer> attempts = new HashMap<>();
    private long minute;

    private final WebSessionCookie webCookie;
    private final WechatGateway gateway;
    private final WechatIdentity wechat;

    public IdentityController(IdentityService identity, WechatGateway gateway, WechatIdentity wechat, WebSessionCookie webCookie) {
        this.gateway = gateway;
        this.wechat = wechat;
        this.identity = identity;
        this.webCookie = webCookie;
    }

    private synchronized void throttle(HttpServletRequest request) {
        long current = System.currentTimeMillis() / 60000;
        if (current != minute) {
            attempts.clear();
            minute = current;
        }
        ApiError.require(
                attempts.size() < 10000
                        && attempts.merge(request.getRemoteAddr(), 1, Integer::sum) <= 25,
                429,
                "RATE_LIMITED");
    }

    @PostMapping(value = "/auth/registrations", consumes = org.springframework.http.MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public void register(@RequestBody Registration body, HttpServletRequest request) {
        webCookie.verifyRequest(request);
        throttle(request);
        identity.register(body.login(), body.password());
    }

    @PostMapping("/auth/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public Object login(@RequestBody Login body, HttpServletRequest request) {
        throttle(request);
        return identity.sessions(body.login(), body.password(), body.deviceKey());
    }


    @PostMapping(value = "/auth/web-sessions", consumes = org.springframework.http.MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Object webLogin(@RequestBody Login body, HttpServletRequest request, HttpServletResponse response) {
        webCookie.verifyRequest(request);
        throttle(request);
        var session = identity.webSessions(body.login(), body.password(), body.deviceKey());
        String token = (String) session.remove("accessToken");
        webCookie.issue(request, response, token, session.get("expiresAt"));
        return session;
    }

    @DeleteMapping("/auth/web-sessions/current")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void webLogout(HttpServletRequest request, HttpServletResponse response) {
        identity.logoutWebCurrent();
        webCookie.clear(request, response);
    }

    @PostMapping("/auth/wechat-sessions")
    @ResponseStatus(HttpStatus.CREATED)
    Object wechat(@RequestBody WechatLogin input, HttpServletRequest request) {
        throttle(request);
        return wechat.login(
                gateway.exchange(input.code()), input.login(), input.password(), input.bind());
    }

    @GetMapping("/me/wechat-bindings")
    public Object bindings() {
        return wechat.list();
    }

    @PostMapping("/me/wechat-bindings")
    public UUID bind(@RequestBody WechatLogin input, HttpServletRequest request) {
        throttle(request);
        return wechat.bind(gateway, input.code());
    }

    @DeleteMapping("/me/wechat-bindings/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlink(@PathVariable UUID id) {
        wechat.unlink(id);
    }

    @GetMapping("/farms/{farm}/command-receipts/{key}")
    Object receipt(@PathVariable UUID farm, @PathVariable UUID key) {
        return wechat.receipt(farm, key);
    }

    @PostMapping("/auth/password-resets")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@RequestBody Reset body, HttpServletRequest request) {
        throttle(request);
        identity.reset(body.challenge(), body.newPassword());
    }

    @GetMapping("/me")
    Object me() {
        return identity.me();
    }

    @PutMapping("/me/context")
    public Object context(@RequestBody Context body) {
        return identity.context(body.spaceId(), body.contextVersion());
    }

    @GetMapping("/me/sessions")
    Object devices() {
        return identity.devices();
    }

    @DeleteMapping("/me/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@PathVariable UUID id, HttpServletRequest request, HttpServletResponse response) {
        if (identity.logout(id) && webCookie.usesCookie(request)) webCookie.clear(request, response);
    }
}
