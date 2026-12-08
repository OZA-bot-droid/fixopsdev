package com.fixops.member.service;

import com.fixops.member.security.RosterCrypto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
public class HouseholdOccupancyProfileService {
    private final JdbcTemplate db;
    private final RosterCrypto crypto;
    public HouseholdOccupancyProfileService(JdbcTemplate db,RosterCrypto crypto){this.db=db;this.crypto=crypto;}
    static long decimal(String value,boolean zeroAllowed){
        if(value==null||!value.matches(zeroAllowed?"0|[1-9][0-9]{0,18}":"[1-9][0-9]{0,18}"))throw invalid();
        try{return Long.parseLong(value);}catch(NumberFormatException ex){throw invalid();}
    }
    private static ResponseStatusException invalid(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"INVALID_INPUT");}
    private static ResponseStatusException conflict(){return new ResponseStatusException(HttpStatus.CONFLICT,"INVALID_STATE_TRANSITION");}

    // Only called by the authorized issuance transaction after org/complex/member/household locks.
    // No public endpoint; never expose decrypted values or overwrite an existing snapshot.
    @Transactional(propagation=Propagation.MANDATORY)
    public void linkRoster(long actor,long org,long complex,long member,long version,long location,
                           String building,String unit,String expectedRosterVersion,String rosterEntryId){
        long expected=decimal(expectedRosterVersion,true),entry=decimal(rosterEntryId,false);
        var rows=db.queryForList("""
            select e.id,e.name,e.contact_ciphertext,e.contact_lookup_hmac,r.id as roster_id
            from roster_entries e join resident_rosters r on r.id=e.roster_id
            where e.id=? and r.organization_id=? and r.complex_id=? and r.version=? and r.status='ACTIVE'
                and e.status='ACTIVE' and e.building_no=? and e.unit_no=?
                and (e.location_id is null or e.location_id=?)
                and (e.move_in is null or e.move_in<=current_date) and e.move_out is null
            for update of r,e
            """,entry,org,complex,expected,building,unit,location);
        if(rows.size()!=1)throw conflict();
        var row=rows.getFirst();
        long roster=((Number)row.get("roster_id")).longValue();
        String name=(String)row.get("name");
        String contact=crypto.verifiedContact(roster,(String)row.get("contact_ciphertext"),(String)row.get("contact_lookup_hmac"));
        String nameCipher=crypto.encryptProfile(member,version,"name",name);
        String contactCipher=crypto.encryptProfile(member,version,"contact",contact);
        if(db.update("""
            insert into household_occupancy_profiles(member_id,occupancy_version,profile_source,roster_entry_id,
                name_ciphertext,contact_ciphertext,created_by,updated_by)
            values (?,?,'ROSTER',?,?,?,?,?)
            """,member,version,entry,nameCipher,contactCipher,actor,actor)!=1)throw conflict();
        db.update("insert into audit_logs(actor_id,operation,target_type,target_id,organization_id) values (?,'HOUSEHOLD_PROFILE_ROSTER_LINK','household',?,?)",actor,Long.toString(member),org);
    }
}
