package com.linyi.pighealth.system.controller;

import com.linyi.pighealth.system.dto.GovernanceControllerRequests.Admin;
import com.linyi.pighealth.system.dto.GovernanceControllerRequests.Input;
import com.linyi.pighealth.system.dto.GovernanceRequests.Farm;
import com.linyi.pighealth.system.dto.GovernanceRequests.Invite;

import com.linyi.pighealth.system.service.GovernanceService;

import com.linyi.pighealth.system.service.GovernanceService.*;

import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class GovernanceController {
    private final GovernanceService service;

    public GovernanceController(GovernanceService service) {
        this.service = service;
    }



    @PostMapping("/platform/admin-grants")
    Object promote(@RequestBody Admin body) {
        return service.admin(body.targetAccountId(), true, body.reason());
    }

    @PostMapping("/platform/admin-grants/{id}/revoke")
    Object revokeAdmin(@PathVariable UUID id, @RequestBody Admin body) {
        return service.admin(id, false, body.reason());
    }

    @GetMapping("/platform/{kind:accounts|farms}")
    public Object list(@PathVariable String kind) {
        return service.platform(kind);
    }

    @PostMapping("/platform/accounts")
    public Object create(@RequestBody Input input) {
        return service.account(input.login(), null, null);
    }

    @PostMapping("/platform/accounts/{id}/challenge")
    public Object reset(@PathVariable UUID id, @RequestBody Input input) {
        return service.account(null, id, input.reason());
    }

    @PostMapping("/platform/accounts/{id}/{action:disable|enable|sign-out-all}")
    Object toggle(@PathVariable UUID id, @PathVariable String action, @RequestBody Input input) {
        return service.toggle(id, action, input.reason());
    }

    @PostMapping("/platform/farms")
    public Object register(@RequestBody Farm input) {
        return service.register(input);
    }

    @PostMapping("/platform/farms/{id}/invitation")
    Object reissue(@PathVariable UUID id, @RequestBody Input input) {
        return service.reissue(id, input.targetIdentity());
    }

    @PostMapping("/platform/farms/{id}/{action:freeze|restore}")
    Object freeze(@PathVariable UUID id, @PathVariable String action, @RequestBody Input input) {
        return service.freeze(id, action, input.reason());
    }

    @GetMapping("/farms/{farm}/{kind:members|invitations}")
    Object members(@PathVariable UUID farm, @PathVariable String kind) {
        return service.list(farm, kind);
    }

    @PostMapping("/farms/{farm}/invitations")
    Object invite(@PathVariable UUID farm, @RequestBody Invite body) {
        return service.invite(farm, body);
    }

    @PostMapping("/invitations/{action:accept|decline}")
    public void respond(@PathVariable String action, @RequestBody Input input) {
        service.respond(input.invitationToken(), action.equals("accept"));
    }

    @PostMapping("/farms/{farm}/invitations/{id}/revoke")
    Object revoke(@PathVariable UUID farm, @PathVariable UUID id) {
        return service.change(farm, id, "revoke", null, null);
    }

    @PutMapping("/farms/{farm}/members/{id}/grants")
    public Object update(@PathVariable UUID farm, @PathVariable UUID id, @RequestBody Invite body) {
        return service.change(farm, id, "grants", body, null);
    }

    @PostMapping("/farms/{farm}/members/{id}/{action:suspend|remove}")
    public Object change(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @PathVariable String action,
            @RequestBody Input input) {
        return service.change(farm, id, action, null, input.reason());
    }
}
