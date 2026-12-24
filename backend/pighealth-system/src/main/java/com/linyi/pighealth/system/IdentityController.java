package com.linyi.pighealth.system;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1")
class IdentityController {
    private final IdentityService identity;
    private final Map<String, Integer> attempts = new HashMap<>();
    private long minute;

    private final WechatGateway gateway;
    private final WechatIdentity wechat;

    IdentityController(IdentityService identity, WechatGateway gateway, WechatIdentity wechat) {
        this.gateway = gateway;
        this.wechat = wechat;
        this.identity = identity;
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

    record Login(String login, String password, String deviceKey) {}

    record Reset(String challenge, String newPassword) {}

    record Context(UUID spaceId, long contextVersion) {}

    @PostMapping("/auth/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    Object login(@RequestBody Login body, HttpServletRequest request) {
        throttle(request);
        return identity.sessions(body.login(), body.password(), body.deviceKey());
    }

    record WechatLogin(String code, boolean bind, String login, String password) {}

    @PostMapping("/auth/wechat-sessions")
    @ResponseStatus(HttpStatus.CREATED)
    Object wechat(@RequestBody WechatLogin input, HttpServletRequest request) {
        throttle(request);
        return wechat.login(
                gateway.exchange(input.code()), input.login(), input.password(), input.bind());
    }

    @GetMapping("/me/wechat-bindings")
    Object bindings() {
        return wechat.list();
    }

    @PostMapping("/me/wechat-bindings")
    UUID bind(@RequestBody WechatLogin input, HttpServletRequest request) {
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
    Object context(@RequestBody Context body) {
        return identity.context(body.spaceId(), body.contextVersion());
    }

    @GetMapping("/me/sessions")
    Object devices() {
        return identity.devices();
    }

    @DeleteMapping("/me/sessions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@PathVariable UUID id) {
        identity.logout(id);
    }
}
