package com.fixops.member.web;

import com.fixops.member.service.ManualRosterService;
import com.fixops.member.service.ResidentExitService;
import com.fixops.member.service.RequestRateLimiter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import java.util.LinkedHashMap;

@RestController
@RequestMapping("/complexes/{complexId}/roster-entries")
public class ManualRosterController {
    private final ManualRosterService service;
    private final ResidentExitService exitService;
    private final RequestRateLimiter limiter;

    public ManualRosterController(ManualRosterService service, ResidentExitService exitService, RequestRateLimiter limiter) {
        this.service = service;
        this.exitService = exitService;
        this.limiter = limiter;
    }

    private long actor(JwtAuthenticationToken token) { return Long.parseLong(token.getName()); }
    private void requirePositive(long complexId) {
        if (complexId <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_INPUT");
    }

    public record Entry(@NotBlank @Size(max=40) String buildingNo,
        @NotBlank @Size(max=40) String unitNo,
        @NotBlank @Size(max=100) String name,
        @NotBlank @Size(max=30) String contact) {}

    @PostMapping
    public ResponseEntity<Map<String,Object>> create(@PathVariable long complexId,
        @Valid @RequestBody Entry req, JwtAuthenticationToken user) {
        requirePositive(complexId);
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
            .body(Api.ok(service.registerManual(actor(user), complexId, req.buildingNo(), req.unitNo(), req.name(), req.contact())));
    }

    @GetMapping
    public ResponseEntity<Map<String,Object>> list(@PathVariable long complexId,
        @RequestParam long organizationId, @RequestParam(defaultValue="0") int page,
        @RequestParam(defaultValue="20") int size, @RequestParam(defaultValue="") String q,
        JwtAuthenticationToken token) {
        requirePositive(complexId);
        if (organizationId <= 0 || page < 0 || page > 10000 || size < 1 || size > 50 || q.length() > 100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        long actor = actor(token);
        // Share rate-limit buckets with the old route until it is removed.
        limiter.check("resident-exit-list", Long.toString(actor), 30, 60);
        var rows = exitService.list(actor, organizationId, complexId, page, size, q.strip());
        var items = rows.stream().map(row -> {
            var item = new LinkedHashMap<String,Object>();
            for (String key : new String[]{"id", "name", "building_no", "unit_no", "connection_id"}) item.put(key, row.get(key));
            return item;
        }).toList();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Api.ok(items));
    }

    public record MoveOut(@NotNull @Positive Long organizationId, @Positive Long expectedConnectionId, boolean confirmed) {}

    @PatchMapping("/{id}/move-out")
    public ResponseEntity<Map<String,Object>> moveOut(@PathVariable long complexId, @PathVariable long id,
        @Valid @RequestBody MoveOut req, JwtAuthenticationToken token) {
        requirePositive(complexId);
        requirePositive(id);
        long actor = actor(token);
        limiter.check("resident-exit-decision", Long.toString(actor), 10, 60);
        // Transitional adapter: retain atomic legacy credential/session cleanup until 6.6c-2/6.6e.
        // No DISCONNECT action is accepted on the roster-specific API.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Api.ok(
            exitService.exit(actor, req.organizationId(), complexId, id, req.expectedConnectionId(), "MOVE_OUT", req.confirmed())));
    }
}
