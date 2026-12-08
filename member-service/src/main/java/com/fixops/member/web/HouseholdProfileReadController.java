package com.fixops.member.web;

import com.fixops.member.service.HouseholdProfileReadService;
import com.fixops.member.service.RequestRateLimiter;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/organizations/{org}/complexes/{complex}/household-accounts/{member}/profile")
public class HouseholdProfileReadController {
    private final HouseholdProfileReadService service;
    private final RequestRateLimiter limiter;
    public HouseholdProfileReadController(HouseholdProfileReadService service,RequestRateLimiter limiter){this.service=service;this.limiter=limiter;}
    @GetMapping
    public ResponseEntity<Map<String,Object>> read(@PathVariable long org,@PathVariable long complex,@PathVariable long member,
        @RequestParam String occupancyVersion,JwtAuthenticationToken user){
        long actor=Long.parseLong(user.getName());
        limiter.check("household-profile-read",Long.toString(actor),30,60);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Api.ok(service.read(actor,org,complex,member,occupancyVersion)));
    }
}
