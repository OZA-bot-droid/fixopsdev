package com.fixops.member.notification;

import com.fixops.member.service.NotificationIngressService;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;
import java.io.IOException;

@Component
@ConditionalOnProperty(name="FIXOPS_MESSAGING_ENABLED",havingValue="true")
public class NotificationEventConsumer {
    private final NotificationIngressService ingress;
    private final ObjectMapper json;
    public NotificationEventConsumer(NotificationIngressService ingress,ObjectMapper json){
        this.ingress=ingress;this.json=json;
    }
    // Independently gated until retry, DLQ and actual broker tests are ready.
    @RabbitListener(queues=NotificationMessagingTopology.INBOX,autoStartup="${FIXOPS_NOTIFICATION_CONSUMER_ENABLED:false}")
    public void receive(Message message,Channel channel) throws IOException {
        long tag=message.getMessageProperties().getDeliveryTag();
        final NotificationIngressService.Event event;
        try{event=NotificationEventDecoder.decode(json,message);}
        catch(IllegalArgumentException invalid){channel.basicReject(tag,false);return;}
        final String disposition;
        try{disposition=ingress.receiveBroker(event);}
        catch(RuntimeException failure){
            // Interim safe parking in DLQ. Bounded retry publishing is next phase.
            channel.basicReject(tag,false);return;
        }
        // Transactional service proxy has committed before acknowledgment.
        if("ACCEPTED".equals(disposition))channel.basicAck(tag,false);
        else channel.basicReject(tag,false);
    }
}
