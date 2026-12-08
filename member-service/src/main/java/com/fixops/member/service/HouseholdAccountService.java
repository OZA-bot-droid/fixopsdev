package com.fixops.member.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class HouseholdAccountService {
    private final JdbcTemplate db;
    private final AssetUnitClient asset;
    private final PasswordEncoder encoder;
    private final SecureRandom random=new SecureRandom();
    public HouseholdAccountService(JdbcTemplate db,AssetUnitClient asset,PasswordEncoder encoder){
        this.db=db;this.asset=asset;this.encoder=encoder;
    }
    private static ResponseStatusException denied(){return new ResponseStatusException(HttpStatus.FORBIDDEN,"ORG_ACCESS_DENIED");}
    private static ResponseStatusException conflict(){return new ResponseStatusException(HttpStatus.CONFLICT,"INVALID_STATE_TRANSITION");}
    private boolean exists(String sql,Object... args){return Boolean.TRUE.equals(db.queryForObject(sql,Boolean.class,args));}
    // Serialize with legacy resident approvals and management-right changes.
    void scope(long actor,long org,long complex){
        db.queryForList("select id from organizations where id=? for update",org);
        db.queryForList("select id from apartment_complexes where id=? for update",complex);
        if(!exists("""
            select exists(select 1 from organization_members om
            join members m on m.id=om.member_id
            join organizations o on o.id=om.organization_id
            join member_complex_access a on a.organization_member_id=om.id
            join complex_managements cm on cm.organization_id=o.id and cm.complex_id=a.complex_id
            join apartment_complexes c on c.id=a.complex_id
            where om.member_id=? and om.organization_id=? and a.complex_id=?
            and om.role='ADMIN' and om.status='ACTIVE' and m.account_type='PERSONAL' and m.email_verified
            and o.kind='BUILDING' and o.status='ACTIVE' and a.access_scope='ADMIN' and a.status='ACTIVE'
            and cm.status='ACTIVE' and c.verification_status='VERIFIED')
            """,actor,org,complex))throw denied();
    }
    private String secret(){byte[] b=new byte[32];random.nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
    static String digest(String code){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8)));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    @Transactional
    public List<Map<String,Object>> list(long actor,long org,long complex,int page,int size){
        scope(actor,org,complex);
        return db.queryForList("""
            select h.member_id,h.location_id,h.building_no,h.unit_no,m.login_id,h.occupancy_status,h.occupancy_version,
                   ac.expires_at as activation_expires_at
            from household_accounts h join members m on m.id=h.member_id
            left join household_activation_codes ac on ac.member_id=h.member_id and ac.consumed_at is null
            where h.organization_id=? and h.complex_id=? order by h.building_no,h.unit_no,h.location_id limit ? offset ?
            """,org,complex,size,(long)page*size);
    }
    @Transactional
    public Map<String,Object> search(long actor,long org,long complex,int page,int size,String query,String state){
        scope(actor,org,complex);
        if(page<0||size<1||size>100||query==null||query.length()>100||state==null||
           !Set.of("ALL","VACANT","PENDING_ACTIVATION","ACTIVE").contains(state))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"INVALID_INPUT");
        String q=query.strip().toLowerCase(Locale.ROOT);
        String filter="""
            from household_accounts h join members m on m.id=h.member_id
            where h.organization_id=? and h.complex_id=?
              and (?='ALL' or h.occupancy_status=?)
              and (?='' or strpos(lower(coalesce(h.building_no,'')||' '||coalesce(h.unit_no,'')||' '||m.login_id),?)>0)
            """;
        Long total=db.queryForObject("select count(*) "+filter,Long.class,org,complex,state,state,q,q);
        var items=db.queryForList("""
            select h.member_id,h.location_id,h.building_no,h.unit_no,m.login_id,h.occupancy_status,h.occupancy_version,
              (select ac.expires_at from household_activation_codes ac where ac.member_id=h.member_id
                and ac.occupancy_version=h.occupancy_version and ac.consumed_at is null) as activation_expires_at
            """+filter+"""
            order by case when h.building_no ~ '^[0-9]+(long actor,long org,long complex){
        scope(actor,org,complex);
        var units=asset.directUnits(org,complex);
        if(units.isEmpty())throw conflict();
        int created=0,skipped=0;
        for(var u:units){
            long location=u.locationId();
            if(exists("select exists(select 1 from household_accounts where location_id=? and (organization_id<>? or complex_id<>?))",location,org,complex))throw conflict();
            if(exists("select exists(select 1 from household_accounts where location_id=?)",location)){skipped++;continue;}
            if(exists("select exists(select 1 from resident_units where location_id=? and status='ACTIVE')",location))throw conflict();
            String login="hh-"+org+"-"+complex+"-"+location;
            Long member=db.queryForObject("""
                insert into members(email,password_hash,display_name,email_verified,platform_admin,account_type,login_id,must_change_password)
                values (null,?,?,false,false,'HOUSEHOLD',?,true) returning id
                """,Long.class,encoder.encode(secret()),u.buildingNo()+" / "+u.unitNo(),login);
            db.update("insert into organization_members(organization_id,member_id,role,status) values (?,?,'USER','ACTIVE')",org,member);
            db.update("""
                insert into household_accounts(member_id,organization_id,complex_id,location_id,building_no,unit_no)
                values (?,?,?,?,?,?)
                """,member,org,complex,location,u.buildingNo(),u.unitNo());
            created++;
        }
        audit(actor,org,complex,"HOUSEHOLD_GENERATE");
        return Map.of("totalUnits",units.size(),"created",created,"skipped",skipped);
    }
    @Transactional
    public Map<String,Object> issue(long actor,long org,long complex,long member){
        scope(actor,org,complex);
        var rows=db.queryForList("""
            select h.occupancy_status,h.occupancy_version,h.location_id,m.login_id
            from household_accounts h join members m on m.id=h.member_id
            join organization_members om on om.member_id=h.member_id and om.organization_id=h.organization_id
            where h.member_id=? and h.organization_id=? and h.complex_id=? and om.status='ACTIVE' and om.role='USER'
            for update of h
            """,member,org,complex);
        if(rows.size()!=1)throw denied();
        var row=rows.getFirst();
        long location=((Number)row.get("location_id")).longValue();
        if(asset.directUnits(org,complex).stream().noneMatch(u->u.locationId()==location))throw conflict();
        String state=(String)row.get("occupancy_status");
        long version=((Number)row.get("occupancy_version")).longValue();
        if("VACANT".equals(state)){
            version++;
            db.update("insert into household_occupancies(member_id,occupancy_version) values (?,?)",member,version);
            db.update("update household_accounts set occupancy_status='PENDING_ACTIVATION',occupancy_version=? where member_id=?",version,member);
        }else if(!"PENDING_ACTIVATION".equals(state))throw conflict();
        String code=secret();
        db.update("""
            insert into household_activation_codes(member_id,occupancy_version,code_hash,expires_at,issued_by)
            values (?,?,?,now()+interval '24 hours',?)
            on conflict(member_id) do update set occupancy_version=excluded.occupancy_version,
            code_hash=excluded.code_hash,expires_at=excluded.expires_at,issued_by=excluded.issued_by,issued_at=now(),consumed_at=null
            """,member,version,digest(code),actor);
        audit(actor,org,member,"HOUSEHOLD_ACTIVATION_ISSUE");
        return Map.of("memberId",member,"loginId",row.get("login_id"),"activationCode",code,"expiresInSeconds",86400);
    }
    private void audit(long actor,long org,long target,String operation){
        db.update("insert into audit_logs(actor_id,operation,target_type,target_id,organization_id) values (?,?,'household',?,?)",actor,operation,Long.toString(target),org);
    }
}
 then length(ltrim(h.building_no,'0')) end nulls last,
              case when h.building_no ~ '^[0-9]+(long actor,long org,long complex){
        scope(actor,org,complex);
        var units=asset.directUnits(org,complex);
        if(units.isEmpty())throw conflict();
        int created=0,skipped=0;
        for(var u:units){
            long location=u.locationId();
            if(exists("select exists(select 1 from household_accounts where location_id=? and (organization_id<>? or complex_id<>?))",location,org,complex))throw conflict();
            if(exists("select exists(select 1 from household_accounts where location_id=?)",location)){skipped++;continue;}
            if(exists("select exists(select 1 from resident_units where location_id=? and status='ACTIVE')",location))throw conflict();
            String login="hh-"+org+"-"+complex+"-"+location;
            Long member=db.queryForObject("""
                insert into members(email,password_hash,display_name,email_verified,platform_admin,account_type,login_id,must_change_password)
                values (null,?,?,false,false,'HOUSEHOLD',?,true) returning id
                """,Long.class,encoder.encode(secret()),u.buildingNo()+" / "+u.unitNo(),login);
            db.update("insert into organization_members(organization_id,member_id,role,status) values (?,?,'USER','ACTIVE')",org,member);
            db.update("""
                insert into household_accounts(member_id,organization_id,complex_id,location_id,building_no,unit_no)
                values (?,?,?,?,?,?)
                """,member,org,complex,location,u.buildingNo(),u.unitNo());
            created++;
        }
        audit(actor,org,complex,"HOUSEHOLD_GENERATE");
        return Map.of("totalUnits",units.size(),"created",created,"skipped",skipped);
    }
    @Transactional
    public Map<String,Object> issue(long actor,long org,long complex,long member){
        scope(actor,org,complex);
        var rows=db.queryForList("""
            select h.occupancy_status,h.occupancy_version,h.location_id,m.login_id
            from household_accounts h join members m on m.id=h.member_id
            join organization_members om on om.member_id=h.member_id and om.organization_id=h.organization_id
            where h.member_id=? and h.organization_id=? and h.complex_id=? and om.status='ACTIVE' and om.role='USER'
            for update of h
            """,member,org,complex);
        if(rows.size()!=1)throw denied();
        var row=rows.getFirst();
        long location=((Number)row.get("location_id")).longValue();
        if(asset.directUnits(org,complex).stream().noneMatch(u->u.locationId()==location))throw conflict();
        String state=(String)row.get("occupancy_status");
        long version=((Number)row.get("occupancy_version")).longValue();
        if("VACANT".equals(state)){
            version++;
            db.update("insert into household_occupancies(member_id,occupancy_version) values (?,?)",member,version);
            db.update("update household_accounts set occupancy_status='PENDING_ACTIVATION',occupancy_version=? where member_id=?",version,member);
        }else if(!"PENDING_ACTIVATION".equals(state))throw conflict();
        String code=secret();
        db.update("""
            insert into household_activation_codes(member_id,occupancy_version,code_hash,expires_at,issued_by)
            values (?,?,?,now()+interval '24 hours',?)
            on conflict(member_id) do update set occupancy_version=excluded.occupancy_version,
            code_hash=excluded.code_hash,expires_at=excluded.expires_at,issued_by=excluded.issued_by,issued_at=now(),consumed_at=null
            """,member,version,digest(code),actor);
        audit(actor,org,member,"HOUSEHOLD_ACTIVATION_ISSUE");
        return Map.of("memberId",member,"loginId",row.get("login_id"),"activationCode",code,"expiresInSeconds",86400);
    }
    private void audit(long actor,long org,long target,String operation){
        db.update("insert into audit_logs(actor_id,operation,target_type,target_id,organization_id) values (?,?,'household',?,?)",actor,operation,Long.toString(target),org);
    }
}
 then ltrim(h.building_no,'0') end nulls last,h.building_no,
              case when h.unit_no ~ '^[0-9]+(long actor,long org,long complex){
        scope(actor,org,complex);
        var units=asset.directUnits(org,complex);
        if(units.isEmpty())throw conflict();
        int created=0,skipped=0;
        for(var u:units){
            long location=u.locationId();
            if(exists("select exists(select 1 from household_accounts where location_id=? and (organization_id<>? or complex_id<>?))",location,org,complex))throw conflict();
            if(exists("select exists(select 1 from household_accounts where location_id=?)",location)){skipped++;continue;}
            if(exists("select exists(select 1 from resident_units where location_id=? and status='ACTIVE')",location))throw conflict();
            String login="hh-"+org+"-"+complex+"-"+location;
            Long member=db.queryForObject("""
                insert into members(email,password_hash,display_name,email_verified,platform_admin,account_type,login_id,must_change_password)
                values (null,?,?,false,false,'HOUSEHOLD',?,true) returning id
                """,Long.class,encoder.encode(secret()),u.buildingNo()+" / "+u.unitNo(),login);
            db.update("insert into organization_members(organization_id,member_id,role,status) values (?,?,'USER','ACTIVE')",org,member);
            db.update("""
                insert into household_accounts(member_id,organization_id,complex_id,location_id,building_no,unit_no)
                values (?,?,?,?,?,?)
                """,member,org,complex,location,u.buildingNo(),u.unitNo());
            created++;
        }
        audit(actor,org,complex,"HOUSEHOLD_GENERATE");
        return Map.of("totalUnits",units.size(),"created",created,"skipped",skipped);
    }
    @Transactional
    public Map<String,Object> issue(long actor,long org,long complex,long member){
        scope(actor,org,complex);
        var rows=db.queryForList("""
            select h.occupancy_status,h.occupancy_version,h.location_id,m.login_id
            from household_accounts h join members m on m.id=h.member_id
            join organization_members om on om.member_id=h.member_id and om.organization_id=h.organization_id
            where h.member_id=? and h.organization_id=? and h.complex_id=? and om.status='ACTIVE' and om.role='USER'
            for update of h
            """,member,org,complex);
        if(rows.size()!=1)throw denied();
        var row=rows.getFirst();
        long location=((Number)row.get("location_id")).longValue();
        if(asset.directUnits(org,complex).stream().noneMatch(u->u.locationId()==location))throw conflict();
        String state=(String)row.get("occupancy_status");
        long version=((Number)row.get("occupancy_version")).longValue();
        if("VACANT".equals(state)){
            version++;
            db.update("insert into household_occupancies(member_id,occupancy_version) values (?,?)",member,version);
            db.update("update household_accounts set occupancy_status='PENDING_ACTIVATION',occupancy_version=? where member_id=?",version,member);
        }else if(!"PENDING_ACTIVATION".equals(state))throw conflict();
        String code=secret();
        db.update("""
            insert into household_activation_codes(member_id,occupancy_version,code_hash,expires_at,issued_by)
            values (?,?,?,now()+interval '24 hours',?)
            on conflict(member_id) do update set occupancy_version=excluded.occupancy_version,
            code_hash=excluded.code_hash,expires_at=excluded.expires_at,issued_by=excluded.issued_by,issued_at=now(),consumed_at=null
            """,member,version,digest(code),actor);
        audit(actor,org,member,"HOUSEHOLD_ACTIVATION_ISSUE");
        return Map.of("memberId",member,"loginId",row.get("login_id"),"activationCode",code,"expiresInSeconds",86400);
    }
    private void audit(long actor,long org,long target,String operation){
        db.update("insert into audit_logs(actor_id,operation,target_type,target_id,organization_id) values (?,?,'household',?,?)",actor,operation,Long.toString(target),org);
    }
}
 then length(ltrim(h.unit_no,'0')) end nulls last,
              case when h.unit_no ~ '^[0-9]+(long actor,long org,long complex){
        scope(actor,org,complex);
        var units=asset.directUnits(org,complex);
        if(units.isEmpty())throw conflict();
        int created=0,skipped=0;
        for(var u:units){
            long location=u.locationId();
            if(exists("select exists(select 1 from household_accounts where location_id=? and (organization_id<>? or complex_id<>?))",location,org,complex))throw conflict();
            if(exists("select exists(select 1 from household_accounts where location_id=?)",location)){skipped++;continue;}
            if(exists("select exists(select 1 from resident_units where location_id=? and status='ACTIVE')",location))throw conflict();
            String login="hh-"+org+"-"+complex+"-"+location;
            Long member=db.queryForObject("""
                insert into members(email,password_hash,display_name,email_verified,platform_admin,account_type,login_id,must_change_password)
                values (null,?,?,false,false,'HOUSEHOLD',?,true) returning id
                """,Long.class,encoder.encode(secret()),u.buildingNo()+" / "+u.unitNo(),login);
            db.update("insert into organization_members(organization_id,member_id,role,status) values (?,?,'USER','ACTIVE')",org,member);
            db.update("""
                insert into household_accounts(member_id,organization_id,complex_id,location_id,building_no,unit_no)
                values (?,?,?,?,?,?)
                """,member,org,complex,location,u.buildingNo(),u.unitNo());
            created++;
        }
        audit(actor,org,complex,"HOUSEHOLD_GENERATE");
        return Map.of("totalUnits",units.size(),"created",created,"skipped",skipped);
    }
    @Transactional
    public Map<String,Object> issue(long actor,long org,long complex,long member){
        scope(actor,org,complex);
        var rows=db.queryForList("""
            select h.occupancy_status,h.occupancy_version,h.location_id,m.login_id
            from household_accounts h join members m on m.id=h.member_id
            join organization_members om on om.member_id=h.member_id and om.organization_id=h.organization_id
            where h.member_id=? and h.organization_id=? and h.complex_id=? and om.status='ACTIVE' and om.role='USER'
            for update of h
            """,member,org,complex);
        if(rows.size()!=1)throw denied();
        var row=rows.getFirst();
        long location=((Number)row.get("location_id")).longValue();
        if(asset.directUnits(org,complex).stream().noneMatch(u->u.locationId()==location))throw conflict();
        String state=(String)row.get("occupancy_status");
        long version=((Number)row.get("occupancy_version")).longValue();
        if("VACANT".equals(state)){
            version++;
            db.update("insert into household_occupancies(member_id,occupancy_version) values (?,?)",member,version);
            db.update("update household_accounts set occupancy_status='PENDING_ACTIVATION',occupancy_version=? where member_id=?",version,member);
        }else if(!"PENDING_ACTIVATION".equals(state))throw conflict();
        String code=secret();
        db.update("""
            insert into household_activation_codes(member_id,occupancy_version,code_hash,expires_at,issued_by)
            values (?,?,?,now()+interval '24 hours',?)
            on conflict(member_id) do update set occupancy_version=excluded.occupancy_version,
            code_hash=excluded.code_hash,expires_at=excluded.expires_at,issued_by=excluded.issued_by,issued_at=now(),consumed_at=null
            """,member,version,digest(code),actor);
        audit(actor,org,member,"HOUSEHOLD_ACTIVATION_ISSUE");
        return Map.of("memberId",member,"loginId",row.get("login_id"),"activationCode",code,"expiresInSeconds",86400);
    }
    private void audit(long actor,long org,long target,String operation){
        db.update("insert into audit_logs(actor_id,operation,target_type,target_id,organization_id) values (?,?,'household',?,?)",actor,operation,Long.toString(target),org);
    }
}
 then ltrim(h.unit_no,'0') end nulls last,h.unit_no,h.location_id
            limit ? offset ?
            """,org,complex,state,state,q,q,size,(long)page*size);
        var counts=db.queryForMap("""
            select count(*) as total,count(*) filter(where occupancy_status='VACANT') as vacant,
                count(*) filter(where occupancy_status='PENDING_ACTIVATION') as pending,
                count(*) filter(where occupancy_status='ACTIVE') as active
            from household_accounts where organization_id=? and complex_id=?
            """,org,complex);
        return Map.of("items",items,"total",total,"summary",counts,"page",page,"size",size);
    }

    @Transactional
    public Map<String,Object> generate(long actor,long org,long complex){
        scope(actor,org,complex);
        var units=asset.directUnits(org,complex);
        if(units.isEmpty())throw conflict();
        int created=0,skipped=0;
        for(var u:units){
            long location=u.locationId();
            if(exists("select exists(select 1 from household_accounts where location_id=? and (organization_id<>? or complex_id<>?))",location,org,complex))throw conflict();
            if(exists("select exists(select 1 from household_accounts where location_id=?)",location)){skipped++;continue;}
            if(exists("select exists(select 1 from resident_units where location_id=? and status='ACTIVE')",location))throw conflict();
            String login="hh-"+org+"-"+complex+"-"+location;
            Long member=db.queryForObject("""
                insert into members(email,password_hash,display_name,email_verified,platform_admin,account_type,login_id,must_change_password)
                values (null,?,?,false,false,'HOUSEHOLD',?,true) returning id
                """,Long.class,encoder.encode(secret()),u.buildingNo()+" / "+u.unitNo(),login);
            db.update("insert into organization_members(organization_id,member_id,role,status) values (?,?,'USER','ACTIVE')",org,member);
            db.update("""
                insert into household_accounts(member_id,organization_id,complex_id,location_id,building_no,unit_no)
                values (?,?,?,?,?,?)
                """,member,org,complex,location,u.buildingNo(),u.unitNo());
            created++;
        }
        audit(actor,org,complex,"HOUSEHOLD_GENERATE");
        return Map.of("totalUnits",units.size(),"created",created,"skipped",skipped);
    }
    @Transactional
    public Map<String,Object> issue(long actor,long org,long complex,long member){
        scope(actor,org,complex);
        var rows=db.queryForList("""
            select h.occupancy_status,h.occupancy_version,h.location_id,m.login_id
            from household_accounts h join members m on m.id=h.member_id
            join organization_members om on om.member_id=h.member_id and om.organization_id=h.organization_id
            where h.member_id=? and h.organization_id=? and h.complex_id=? and om.status='ACTIVE' and om.role='USER'
            for update of h
            """,member,org,complex);
        if(rows.size()!=1)throw denied();
        var row=rows.getFirst();
        long location=((Number)row.get("location_id")).longValue();
        if(asset.directUnits(org,complex).stream().noneMatch(u->u.locationId()==location))throw conflict();
        String state=(String)row.get("occupancy_status");
        long version=((Number)row.get("occupancy_version")).longValue();
        if("VACANT".equals(state)){
            version++;
            db.update("insert into household_occupancies(member_id,occupancy_version) values (?,?)",member,version);
            db.update("update household_accounts set occupancy_status='PENDING_ACTIVATION',occupancy_version=? where member_id=?",version,member);
        }else if(!"PENDING_ACTIVATION".equals(state))throw conflict();
        String code=secret();
        db.update("""
            insert into household_activation_codes(member_id,occupancy_version,code_hash,expires_at,issued_by)
            values (?,?,?,now()+interval '24 hours',?)
            on conflict(member_id) do update set occupancy_version=excluded.occupancy_version,
            code_hash=excluded.code_hash,expires_at=excluded.expires_at,issued_by=excluded.issued_by,issued_at=now(),consumed_at=null
            """,member,version,digest(code),actor);
        audit(actor,org,member,"HOUSEHOLD_ACTIVATION_ISSUE");
        return Map.of("memberId",member,"loginId",row.get("login_id"),"activationCode",code,"expiresInSeconds",86400);
    }
    private void audit(long actor,long org,long target,String operation){
        db.update("insert into audit_logs(actor_id,operation,target_type,target_id,organization_id) values (?,?,'household',?,?)",actor,operation,Long.toString(target),org);
    }
}
