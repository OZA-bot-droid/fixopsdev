package com.fixops.workorder.workorder.service;

import com.fixops.workorder.common.security.service.MemberAuthorizationService;
import com.fixops.workorder.common.security.domain.MemberRole;
import com.fixops.workorder.common.response.BusinessException;
import com.fixops.workorder.common.response.ErrorCode;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.time.Instant;

@Service
public class AdminStatisticsService {
    private final JdbcTemplate db;
    private final MemberAuthorizationService authorization;
    public AdminStatisticsService(JdbcTemplate db,MemberAuthorizationService authorization){this.db=db;this.authorization=authorization;}
    public record Activity(String actorId,long created,long assignments,long statusChanges){}
    public record Result(String organizationId,String complexId,int days,Instant checkedAt,List<Activity> items,boolean truncated){}
    private static final org.slf4j.Logger AUDIT=org.slf4j.LoggerFactory.getLogger("fixops.audit.statistics");
    @Transactional(readOnly=true)
    public Result read(String bearer,Long org,Long complex,int days){
        Long actor=null;
        try {
        if(org==null||org<=0||(complex!=null&&complex<=0)||!List.of(7,30,90).contains(days))throw new BusinessException(ErrorCode.INVALID_INPUT);
        actor=authorize(bearer,org,complex).memberId();
        Instant checked=Instant.now();
        var rows=db.query("""
            with scoped as (
              select id,reported_by,created_at from work_order
              where organization_id=? and complex_id is not distinct from cast(? as bigint)
            ), events as (
              select h.changed_by as actor,1 as created,0 as assignments,0 as changes from work_order_history h join scoped s on s.id=h.work_order_id
              where h.from_status is null and h.actor_role='ADMIN' and h.created_at>=? and h.created_at<?
              union all
              select h.changed_by,0,1,0 from work_order_assignment_history h join scoped s on s.id=h.work_order_id
              where h.actor_role='ADMIN' and h.created_at>=? and h.created_at<?
              union all
              select h.changed_by,0,0,1 from work_order_history h join scoped s on s.id=h.work_order_id
              where h.from_status is not null and h.actor_role='ADMIN' and h.created_at>=? and h.created_at<?
            )
            select actor,sum(created) as created,sum(assignments) as assignments,sum(changes) as changes
            from events group by actor order by actor limit 101
            """,(r,n)->new Activity(Long.toString(r.getLong("actor")),r.getLong("created"),r.getLong("assignments"),r.getLong("changes")),
            org,complex,java.sql.Timestamp.from(checked.minusSeconds(days*86400L)),java.sql.Timestamp.from(checked),
            java.sql.Timestamp.from(checked.minusSeconds(days*86400L)),java.sql.Timestamp.from(checked),
            java.sql.Timestamp.from(checked.minusSeconds(days*86400L)),java.sql.Timestamp.from(checked));
        var confirmed=authorize(bearer,org,complex);
        if(!java.util.Objects.equals(actor,confirmed.memberId()))throw new BusinessException(ErrorCode.ORG_ACCESS_DENIED);
        AUDIT.info("STATISTICS_READ outcome=SUCCESS actor={} org={} complex={} days={}",actor,org,complex,days);
        return new Result(org.toString(),complex==null?null:complex.toString(),days,checked,List.copyOf(rows.subList(0,Math.min(100,rows.size()))),rows.size()>100);
        } catch(RuntimeException ex){
            AUDIT.warn("STATISTICS_READ outcome=FAILED actor={} org={} complex={} days={} errorType={}",actor,org,complex,days,ex.getClass().getSimpleName());
            throw ex;
        }
    }
    private com.fixops.workorder.common.security.dto.AuthorizationDecision authorize(String bearer,Long org,Long complex){
        var decision=authorization.requireWorkOrderOperation(bearer,org,complex,"STATISTICS_READ");
        if(decision==null||!Boolean.TRUE.equals(decision.allowed())||decision.role()!=MemberRole.ADMIN)
            throw new BusinessException(ErrorCode.ORG_ACCESS_DENIED);
        return decision;
    }
}
