package com.fixops.member.service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Roster maintenance only; no enrollment, approval or account issuance. */
@Service
public class RosterEntryManagementService {
    private final JdbcTemplate db;
    private final AuthService auth;

    public RosterEntryManagementService(JdbcTemplate db, AuthService auth) {
        this.db = db;
        this.auth = auth;
    }
    private static ResponseStatusException fail(HttpStatus status, String code) {
        return new ResponseStatusException(status, code);
    }
    private static ResponseStatusException conflict() {
        return fail(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION");
    }
    private static long num(Map<String,Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }
    private void scope(long actor, long org, long complex) {
        db.queryForList("select id from organizations where id=? for update", org);
        db.queryForList("select id from apartment_complexes where id=? for update", complex);
        if (!Boolean.TRUE.equals(db.queryForObject("""
            select exists(select 1 from complex_managements cm join organizations o on o.id=cm.organization_id
            join apartment_complexes c on c.id=cm.complex_id join organization_members m on m.organization_id=o.id
            join member_complex_access a on a.organization_member_id=m.id and a.complex_id=c.id
            where o.id=? and c.id=? and m.member_id=? and o.kind='BUILDING' and o.status='ACTIVE'
            and cm.status='ACTIVE' and c.verification_status='VERIFIED' and m.role='ADMIN' and m.status='ACTIVE'
            and a.access_scope='ADMIN' and a.status='ACTIVE')
            """, Boolean.class, org, complex, actor)))
            throw fail(HttpStatus.FORBIDDEN, "ORG_ACCESS_DENIED");
    }
    @Transactional
    public List<Map<String,Object>> list(long actor, long org, long complex, int page, int size, String q) {
        if (actor<=0 || org<=0 || complex<=0 || page<0 || page>10000 || size<1 || size>50 || q==null || q.length()>100)
            throw fail(HttpStatus.BAD_REQUEST, "INVALID_INPUT");
        scope(actor,org,complex);
        return db.queryForList("""
            select e.id,e.name,e.building_no,e.unit_no,u.id as connection_id
            from roster_entries e join resident_rosters r on r.id=e.roster_id
            left join resident_units u on u.roster_entry_id=e.id and u.status='ACTIVE'
            where r.organization_id=? and r.complex_id=? and r.status='ACTIVE' and e.status='ACTIVE'
            and (strpos(lower(e.name),lower(?))>0 or strpos(e.building_no,?)>0 or strpos(e.unit_no,?)>0)
            order by e.id limit ? offset ?
            """, org,complex,q,q,q,size,(long)page*size);
    }
    @Transactional
    public Map<String,Object> moveOut(long actor, long org, long complex, long entry, Long expectedConnection, boolean confirmed) {
        if (!confirmed || actor<=0 || org<=0 || complex<=0 || entry<=0 || (expectedConnection!=null && expectedConnection<=0))
            throw fail(HttpStatus.BAD_REQUEST,"INVALID_INPUT");
        scope(actor,org,complex);
        var rows=db.queryForList("""
            select e.id,e.roster_id,e.building_no,e.unit_no,e.contact_lookup_hmac,e.status
            from roster_entries e join resident_rosters r on r.id=e.roster_id
            where e.id=? and r.organization_id=? and r.complex_id=? and r.status='ACTIVE' for update of e,r
            """,entry,org,complex);
        if(rows.size()!=1)throw fail(HttpStatus.NOT_FOUND,"RESOURCE_NOT_FOUND");
        var e=rows.getFirst();
        if(!"ACTIVE".equals(e.get("status")))throw conflict();

        // Temporary cleanup of old grants, not a registration or conversion path.
        // Remove these legacy table references only in Phase 6.6e, after dependency review.
        var links=db.queryForList("""
            select u.id,u.organization_member_id,u.complex_id,m.member_id,m.organization_id,m.role
            from resident_units u join organization_members m on m.id=u.organization_member_id
            where u.roster_entry_id=? and u.status='ACTIVE' for update of u,m
            """,entry);
        if(links.size()>1)throw conflict();
        Map<String,Object> link=links.isEmpty()?null:links.getFirst();
        Long actual=link==null?null:num(link,"id");
        if(!Objects.equals(actual,expectedConnection))throw conflict();
        Long member=null;
        if(link!=null){
            if(num(link,"organization_id")!=org||num(link,"complex_id")!=complex||!"USER".equals(link.get("role")))throw conflict();
            member=num(link,"member_id");
            if(member==actor)throw fail(HttpStatus.FORBIDDEN,"ORG_ACCESS_DENIED");
            db.queryForList("select id from members where id=? for update",member);
            if(db.update("update resident_units set status='REVOKED',revoked_at=now() where id=? and status='ACTIVE'",actual)!=1)throw conflict();
            db.update("""
                update member_complex_access a set status='REVOKED'
                where a.organization_member_id=? and a.complex_id=? and a.access_scope='RESIDENT' and a.status='ACTIVE'
                and not exists(select 1 from resident_units u where u.organization_member_id=a.organization_member_id and u.complex_id=a.complex_id and u.status='ACTIVE')
                """,num(link,"organization_member_id"),complex);
            db.update("""
                with closed as (update direct_resident_applications set status='REJECTED',reviewed_by=?,reviewed_at=now()
                where member_id=? and organization_id=? and complex_id=? and building_no=? and unit_no=? and status='PENDING_REVIEW' returning id)
                insert into audit_logs(actor_id,operation,target_type,target_id,organization_id,before_state,after_state)
                select ?,'DIRECT_RESIDENT_EXIT_REJECT','direct_resident_application',id::text,?,'PENDING_REVIEW','REJECTED' from closed
                """,actor,member,org,complex,e.get("building_no"),e.get("unit_no"),actor,org);
        }
        db.update("""
            with closed as (update resident_enrollments set status='REJECTED',reviewed_by=?,reviewed_at=now()
                where roster_id=? and organization_id=? and complex_id=? and building_no=? and unit_no=? and contact_lookup_hmac=?
                and status in ('PENDING_VERIFICATION','PENDING_REVIEW') returning id,challenge_id),
            invalidated as (update verification_challenges v set consumed_at=now() from closed c where v.id=c.challenge_id and v.consumed_at is null returning v.id)
            insert into audit_logs(actor_id,operation,target_type,target_id,organization_id,after_state)
            select ?,'RESIDENT_EXIT_REJECT','resident_enrollment',id::text,?,'REJECTED' from closed
            """,actor,e.get("roster_id"),org,complex,e.get("building_no"),e.get("unit_no"),e.get("contact_lookup_hmac"),actor,org);
        db.update("update resident_registration_codes set revoked_at=now() where roster_entry_id=? and consumed_at is null and revoked_at is null",entry);
        if(db.update("update roster_entries set status='MOVED_OUT',move_out=current_date where id=? and status='ACTIVE' and (move_in is null or move_in<=current_date)",entry)!=1)throw conflict();
        db.update("update resident_rosters set version=version+1 where id=?",e.get("roster_id"));
        db.update("insert into audit_logs(actor_id,operation,target_type,target_id,organization_id,before_state,after_state) values (?,?,'roster_entry',?,?,?,?)",actor,"RESIDENT_MANUAL_MOVE_OUT",Long.toString(entry),org,link==null?"ACTIVE_UNLINKED":"ACTIVE_LINKED","MOVED_OUT");
        if(member!=null)auth.revokeMemberSessions(member);
        // Household accounts and their occupancy/session state are intentionally untouched.
        return Map.of("id",entry,"status","MOVED_OUT","linked",false);
    }
}
