package com.fixops.member.notification;
import com.fixops.member.service.NotificationIngressService;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.*;
import tools.jackson.databind.ObjectMapper;
import java.util.UUID;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class NotificationEventConsumerTest {
    final NotificationIngressService ingress=mock(NotificationIngressService.class);
    final Channel channel=mock(Channel.class);
    final ObjectMapper json=new ObjectMapper();
    final NotificationEventConsumer consumer=new NotificationEventConsumer(ingress,json);
    Message message(int version){
        String id=UUID.randomUUID().toString();
        var p=new MessageProperties();
        p.setMessageId(id);p.setContentType("application/json");p.setDeliveryTag(7);
        p.setReceivedExchange("fixops.events");p.setReceivedRoutingKey("workorder.reported");
        String body="""
            {"schemaVersion":%d,"eventId":"%s","reportId":1,"workOrderId":null,"organizationId":2,"complexId":3,"locationId":4,"reporterMemberId":5,"reporterOccupancyVersion":2,"eventType":"WORK_ORDER_REPORTED","occurredAt":"2026-12-08T00:00:00Z"}
            """.formatted(version,id);
        return new Message(body.getBytes(java.nio.charset.StandardCharsets.UTF_8),p);
    }
    @Test void acceptedEventAcknowledged() throws Exception{
        when(ingress.receiveBroker(any())).thenReturn("ACCEPTED");
        consumer.receive(message(1),channel);
        var order=inOrder(ingress,channel);
        order.verify(ingress).receiveBroker(argThat(e->e.reporterOccupancyVersion()==2L));
        order.verify(channel).basicAck(7,false);
    }
    @Test void invalidVersionNeverReachesIngress() throws Exception{
        consumer.receive(message(2),channel);
        verifyNoInteractions(ingress);
        verify(channel).basicReject(7,false);
    }
    @Test void failedTransactionNeverAcknowledged() throws Exception{
        when(ingress.receiveBroker(any())).thenThrow(new IllegalStateException());
        consumer.receive(message(1),channel);
        verify(channel,never()).basicAck(anyLong(),anyBoolean());
        verify(channel).basicReject(7,false);
    }
}
