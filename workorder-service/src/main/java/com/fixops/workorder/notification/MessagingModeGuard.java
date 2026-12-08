package com.fixops.workorder.notification;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class MessagingModeGuard {
    public MessagingModeGuard(@Value("${FIXOPS_MESSAGING_ENABLED:false}") boolean messaging,
        @Value("${WORKORDER_NOTIFICATION_RELAY_ENABLED:false}") boolean httpRelay,
        @Value("${RABBITMQ_USER:fixops_local}") String user,
        @Value("${RABBITMQ_PASSWORD:}") String password){
        if(messaging&&httpRelay)throw new IllegalStateException("HTTP relay and RabbitMQ are mutually exclusive");
        if(messaging&&(user.isBlank()||"guest".equals(user)||password.length()<32))
            throw new IllegalStateException("RabbitMQ requires a dedicated user and strong password");
    }
}
