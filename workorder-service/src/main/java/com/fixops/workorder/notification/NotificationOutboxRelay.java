package com.fixops.workorder.notification;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.UUID;
import org.slf4j.LoggerFactory;

@Component
@ConditionalOnProperty(name="WORKORDER_NOTIFICATION_RELAY_ENABLED",havingValue="true")
public class NotificationOutboxRelay {
    private final JdbcTemplate db;
    private final RestClient client;
    private final String key;
    public NotificationOutboxRelay(JdbcTemplate db,@Value("${fixops.member.url}") String url,
        @Value("${WORKORDER_NOTIFICATION_KEY:}") String key){
        if(key.length()<43)throw new IllegalArgumentException("Notification relay requires a dedicated key");
        this.db=db;this.key=key;
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        client=RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }
    record Event(UUID eventId,Long reportId,Long workOrderId,Long organizationId,Long complexId,Long locationId,
                 Long reporterMemberId,Long reporterOccupancyVersion,String eventType,Instant occurredAt){}
    record Ack(UUID eventId,String disposition){}
    record Envelope(Boolean success,Ack data){}
    @Scheduled(fixedDelayString="5000", scheduler="notificationScheduler")
    public void deliver(){
        // Bounded batch, personal only while household notification production is gated.
        var events=db.query("""
            select * from notification_event_outbox
            where delivered_at is null and published_at is null and reporter_occupancy_version is null and next_attempt_at<=now()
            order by occurred_at,event_id limit 10
            """,(rs,i)->new Event(rs.getObject("event_id",UUID.class),rs.getLong("report_id"),
                rs.getObject("work_order_id",Long.class),rs.getLong("organization_id"),
                rs.getObject("complex_id",Long.class),rs.getLong("location_id"),rs.getLong("reporter_member_id"),
                rs.getObject("reporter_occupancy_version",Long.class),rs.getString("event_type"),
                rs.getTimestamp("occurred_at").toInstant()));
        for(var e:events){
            // Lease via atomic update, network call outside DB transaction; replay safe at receiver.
            int claimed=db.update("""
                update notification_event_outbox set next_attempt_at=now()+interval '60 seconds', attempt_count=attempt_count+1
                where event_id=? and delivered_at is null and published_at is null and next_attempt_at<=now()
                """,e.eventId());
            if(claimed==0)continue;
            try{
                var ack=client.post().uri("/internal/notifications/workorder")
                    .header("X-FixOps-Notification-Key",key).body(e).retrieve().body(Envelope.class);
                if(ack!=null&&Boolean.TRUE.equals(ack.success())&&ack.data()!=null&&e.eventId().equals(ack.data().eventId())
                    &&"ACCEPTED".equals(ack.data().disposition()))
                    db.update("update notification_event_outbox set delivered_at=now() where event_id=? and delivered_at is null",e.eventId());
            }catch(RuntimeException ex){
                LoggerFactory.getLogger(getClass()).warn("Notification event {} deferred: {}",e.eventId(),ex.getClass().getSimpleName());
            }
        }
    }
}
