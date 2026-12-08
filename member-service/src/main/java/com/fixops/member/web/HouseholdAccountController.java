package com.fixops.member.web;
import com.fixops.member.service.HouseholdAccountService;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;

@RestController
@RequestMapping("/organizations/{org}/complexes/{complex}/household-accounts")
public class HouseholdAccountController {
    private final HouseholdAccountService service;
    public HouseholdAccountController(HouseholdAccountService service){this.service=service;}
    private long actor(JwtAuthenticationToken token){return Long.parseLong(token.getName());}
    private ResponseEntity<Map<String,Object>> response(Object data){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Api.ok(data));}
    @GetMapping
    public ResponseEntity<Map<String,Object>> list(@PathVariable long org,@PathVariable long complex,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,JwtAuthenticationToken token){
        if(page<0||size<1||size>100)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"INVALID_INPUT");
        return response(service.list(actor(token),org,complex,page,size));
    }
    @PostMapping("/generate")
    public ResponseEntity<Map<String,Object>> generate(@PathVariable long org,@PathVariable long complex,JwtAuthenticationToken token){return response(service.generate(actor(token),org,complex));}
    @PostMapping("/{member}/activation-code")
    public ResponseEntity<Map<String,Object>> issue(@PathVariable long org,@PathVariable long complex,@PathVariable long member,JwtAuthenticationToken token){return response(service.issue(actor(token),org,complex,member));}
}
