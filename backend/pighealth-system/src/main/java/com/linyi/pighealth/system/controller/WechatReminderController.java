package com.linyi.pighealth.system.controller;

import com.linyi.pighealth.system.dto.IdentityRequests.WechatConsent;
import com.linyi.pighealth.system.service.WechatReminders;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
public class WechatReminderController {
    private final WechatReminders service;
    public WechatReminderController(WechatReminders service) { this.service=service; }

    @PostMapping("/api/v1/farms/{farm}/wechat-reminders")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void subscribe(@PathVariable UUID farm,@RequestBody WechatConsent request) {
        service.authorize(farm,request);
    }
}
