package com.fixops.member.web;
import com.fixops.member.service.NotificationIngressService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name="FIXOPS_MESSAGING_ENABLED",havingValue="false",matchIfMissing=true)
@RestController
@RequestMapping("/internal/notifications")
public class InternalNotificationController {
    private final NotificationIngressService service;
    private final String key;
    public InternalNotificationController(NotificationIngressService service,
        @Value("${WORKORDER_NOTIFICATION_KEY:}") String key){this.service=service;this.key=key;}
    @PostMapping("/workorder")
    public Map<String,Object> receive(@RequestHeader(value="X-FixOps-Notification-Key",required=false) String credential,
        @Valid @RequestBody NotificationIngressService.Event event){
        if(key.length()<43||credential==null||!MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8),credential.getBytes(StandardCharsets.UTF_8)))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,"ORG_ACCESS_DENIED");
        return Api.ok(Map.of("eventId",event.eventId(),"disposition",service.receive(event)));
    }
}
