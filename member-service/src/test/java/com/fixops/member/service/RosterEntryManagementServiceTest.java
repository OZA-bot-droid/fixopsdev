package com.fixops.member.service;

import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class RosterEntryManagementServiceTest {
    JdbcTemplate db;
    AuthService auth;
    RosterEntryManagementService service;
    @BeforeEach void setup(){db=mock(JdbcTemplate.class);auth=mock(AuthService.class);service=new RosterEntryManagementService(db,auth);}
    void scope(){when(db.queryForObject(contains("complex_managements"),eq(Boolean.class),eq(10L),eq(20L),eq(1L))).thenReturn(true);}
    void entry(String status){when(db.queryForList(contains("for update of e,r"),eq(30L),eq(10L),eq(20L))).thenReturn(List.of(Map.of("id",30L,"roster_id",40L,"building_no","101","unit_no","1001","contact_lookup_hmac","fixture","status",status)));}
    void link(long org){when(db.queryForList(contains("for update of u,m"),eq(30L))).thenReturn(List.of(Map.of("id",50L,"organization_member_id",60L,"complex_id",20L,"member_id",2L,"organization_id",org,"role","USER")));}
    void status(int expected,org.junit.jupiter.api.function.Executable task){assertEquals(expected,assertThrows(ResponseStatusException.class,task).getStatusCode().value());verifyNoInteractions(auth);}
    @Test void confirmationRequired(){status(400,()->service.moveOut(1,10,20,30,null,false));verifyNoInteractions(db);}
    @Test void invalidId(){status(400,()->service.moveOut(1,10,20,0,null,true));verifyNoInteractions(db);}
    @Test void nonAdmin(){status(403,()->service.moveOut(1,10,20,30,null,true));}
    @Test void nonAdminCannotList(){status(403,()->service.list(1,10,20,0,20,""));}
    @Test void alreadyMovedOut(){scope();entry("MOVED_OUT");status(409,()->service.moveOut(1,10,20,30,null,true));}
    @Test void staleConnection(){scope();entry("ACTIVE");link(10);status(409,()->service.moveOut(1,10,20,30,51L,true));}
    @Test void crossOrgLink(){scope();entry("ACTIVE");link(99);status(409,()->service.moveOut(1,10,20,30,50L,true));}
    @Test void unlinkedMoveOut(){scope();entry("ACTIVE");when(db.update(contains("update roster_entries set status='MOVED_OUT'"),eq(30L))).thenReturn(1);assertEquals("MOVED_OUT",service.moveOut(1,10,20,30,null,true).get("status"));verifyNoInteractions(auth);verify(db).update(contains("update resident_rosters set version"),eq(40L));}
    @Test void linkedMoveOutRevokesOldGrant(){scope();entry("ACTIVE");link(10);when(db.update(contains("update resident_units set status='REVOKED'"),eq(50L))).thenReturn(1);when(db.update(contains("update roster_entries set status='MOVED_OUT'"),eq(30L))).thenReturn(1);assertEquals("MOVED_OUT",service.moveOut(1,10,20,30,50L,true).get("status"));verify(db).update(contains("not exists(select 1 from resident_units"),eq(60L),eq(20L));verify(auth).revokeMemberSessions(2L);}
}
