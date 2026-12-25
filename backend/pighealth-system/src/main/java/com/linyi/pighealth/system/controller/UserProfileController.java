package com.linyi.pighealth.system.controller;

import com.linyi.pighealth.system.dto.ProfileRequests.*;
import com.linyi.pighealth.system.service.UserProfileService;
import com.linyi.pighealth.system.vo.ProfileViews.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/me/profile")
public class UserProfileController {
    private final UserProfileService service;
    public UserProfileController(UserProfileService service) { this.service = service; }

    @GetMapping
    public Profile get() { return service.get(); }
    @PutMapping
    public Profile edit(@RequestBody Edit input) { return service.edit(input); }
    @PostMapping("/avatar")
    public Profile avatar(@RequestParam("file") MultipartFile file) { return service.avatar(file); }
    @DeleteMapping("/avatar")
    public Profile clearAvatar() { return service.clearAvatar(); }
    @PostMapping("/email/code")
    public Delivery code(@RequestBody EmailRequest input) { return service.requestEmail(input); }
    @PostMapping("/email/verify")
    public Profile verify(@RequestBody EmailVerification input) { return service.verifyEmail(input); }
}
