package com.fixops.member.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import jakarta.annotation.PostConstruct;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

@Component
public class VerificationDelivery {
    private final Environment environment;
    private final String provider, endpoint, secret, demoEmails, demoPhones;
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    public VerificationDelivery(Environment environment,
        @Value("${fixops.verification.provider:disabled}") String provider,
        @Value("${fixops.verification.endpoint:}") String endpoint,
        @Value("${fixops.verification.secret:}") String secret,
        @Value("${fixops.verification.demo-emails:}") String demoEmails,
        @Value("${fixops.verification.demo-phones:}") String demoPhones){
        this.environment=environment;this.provider=provider;this.endpoint=endpoint;this.secret=secret;this.demoEmails=demoEmails;this.demoPhones=demoPhones;
    }
    @PostConstruct
    void validate(){
        if("mock".equals(provider)&&(!Arrays.asList(environment.getActiveProfiles()).contains("demo")||
            Arrays.stream(environment.getActiveProfiles()).anyMatch(p->Set.of("prod","production").contains(p))))
            throw new IllegalStateException("Mock verification requires demo-only profile");
    }
    public boolean mock(){return "mock".equals(provider);}
    public void send(String purpose,String destination,String code){
        if(mock()){
            String allowed="EMAIL".equals(purpose)?demoEmails:demoPhones;
            if(Arrays.stream(allowed.split(",")).map(String::trim).noneMatch(destination::equals))
                throw unavailable();
            return;
        }
        if(!"webhook".equals(provider)||!endpoint.startsWith("https://")||secret.isBlank())throw unavailable();
        try{
            String body="purpose="+encode(purpose)+"&destination="+encode(destination)+"&code="+encode(code);
            var request=HttpRequest.newBuilder(URI.create(endpoint)).timeout(Duration.ofSeconds(5))
                .header("Authorization","Bearer "+secret).header("Content-Type","application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            var response=client.send(request,HttpResponse.BodyHandlers.discarding());
            if(response.statusCode()<200||response.statusCode()>=300)throw unavailable();
        }catch(InterruptedException ex){Thread.currentThread().interrupt();throw unavailable();}
        catch(java.io.IOException|IllegalArgumentException ex){throw unavailable();}
    }
    private String encode(String value){return java.net.URLEncoder.encode(value,java.nio.charset.StandardCharsets.UTF_8);}
    private ResponseStatusException unavailable(){return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"DEPENDENCY_UNAVAILABLE");}
}
