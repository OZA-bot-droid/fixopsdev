package com.fixops.member.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

@Component
public class VerificationDelivery {
    private final Environment environment;
    private final String emailProvider, smsProvider, endpoint, secret, demoEmails, demoPhones, mailFrom;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final HttpClient client=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    public VerificationDelivery(Environment environment,
        @Value("${fixops.verification.email-provider:disabled}") String emailProvider,
        @Value("${fixops.verification.sms-provider:disabled}") String smsProvider,
        ObjectProvider<JavaMailSender> mailSender,
        @Value("${fixops.verification.mail-from:}") String mailFrom,
        @Value("${fixops.verification.endpoint:}") String endpoint,
        @Value("${fixops.verification.secret:}") String secret,
        @Value("${fixops.verification.demo-emails:}") String demoEmails,
        @Value("${fixops.verification.demo-phones:}") String demoPhones){
        this.environment=environment;this.emailProvider=emailProvider;this.smsProvider=smsProvider;this.mailSender=mailSender;this.mailFrom=mailFrom;this.endpoint=endpoint;this.secret=secret;this.demoEmails=demoEmails;this.demoPhones=demoPhones;
    }
    @PostConstruct
    void validate(){
        if(!Set.of("disabled","mock","webhook","smtp").contains(emailProvider)||!Set.of("disabled","mock","webhook").contains(smsProvider))
            throw new IllegalStateException("Unsupported verification provider");
        if("smtp".equals(emailProvider)&&(mailFrom.isBlank()||mailSender.getIfAvailable()==null
            ||environment.getProperty("spring.mail.username","").isBlank()
            ||environment.getProperty("spring.mail.password","").isBlank()))
            throw new IllegalStateException("SMTP verification requires MAIL_USERNAME, MAIL_PASSWORD and MAIL_FROM");
        if(("mock".equals(emailProvider)||"mock".equals(smsProvider))&&(!Arrays.asList(environment.getActiveProfiles()).contains("demo")||
            Arrays.stream(environment.getActiveProfiles()).anyMatch(p->Set.of("prod","production").contains(p))))
            throw new IllegalStateException("Mock verification requires demo-only profile");
    }
    private String provider(String purpose){
        return switch(purpose){case "EMAIL"->emailProvider;case "RESIDENT"->smsProvider;default->throw unavailable();};
    }
    public boolean residentSmsEnabled(){return !"disabled".equals(smsProvider);}
    public boolean mock(String purpose){return "mock".equals(provider(purpose));}
    public void send(String purpose,String destination,String code){
        String provider=provider(purpose);
        if(mock(purpose)){
            String allowed="EMAIL".equals(purpose)?demoEmails:demoPhones;
            if(Arrays.stream(allowed.split(",")).map(String::trim).noneMatch(destination::equals))
                throw unavailable();
            return;
        }
        if("smtp".equals(provider)){
            try {
                var message=new SimpleMailMessage();
                message.setFrom(mailFrom);
                message.setTo(destination);
                message.setSubject("[FixOps] 이메일 인증번호");
                message.setText("FixOps 이메일 인증번호: "+code+"\n유효시간은 5분입니다. 본인이 요청하지 않았다면 무시해 주세요.");
                mailSender.getObject().send(message);
                return;
            } catch(MailException ex){throw unavailable();}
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
