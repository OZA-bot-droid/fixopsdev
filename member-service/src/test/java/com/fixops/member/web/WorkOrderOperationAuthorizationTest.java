package com.fixops.member.web;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class WorkOrderOperationAuthorizationTest {
    final JdbcTemplate db=mock(JdbcTemplate.class);
    final String key="x".repeat(48);
    final InternalAuthorizationController controller=new InternalAuthorizationController(db,key,key,"","");
    final JwtAuthenticationToken actor=new JwtAuthenticationToken(Jwt.withTokenValue("test").header("alg","RS256").subject("5").build());
    InternalAuthorizationController.WorkOrderOperationScope scope(String op){return new InternalAuthorizationController.WorkOrderOperationScope(20L,30L,op);}
    @Test void reportConversionRequiresBothGrantsInOneBatch(){
        when(db.queryForList(contains("om.role='TECHNICIAN'"),eq(20L),eq(5L),eq(30L),eq(30L))).thenReturn(List.of());
        when(db.queryForList(contains("with requested as"),eq("WORKORDER_WRITE,REPORT_MANAGE"),eq(30L),eq(20L),eq(5L)))
            .thenReturn(List.of(Map.of("membership_id",6L,"kind","BUILDING","is_owner",false)));
        var response=controller.checkWorkOrderOperation("workorder",key,scope("WORKORDER_CREATE_FROM_REPORT"),actor);
        assertEquals("DELEGATED",((Map<?,?>)response.getBody().get("data")).get("adminKind"));
        verify(db).queryForList(contains("with requested as"),eq("WORKORDER_WRITE,REPORT_MANAGE"),eq(30L),eq(20L),eq(5L));
    }
    @Test void missingCombinedGrantDeniedWithoutRetry(){
        when(db.queryForList(contains("om.role='TECHNICIAN'"),eq(20L),eq(5L),eq(30L),eq(30L))).thenReturn(List.of());
        when(db.queryForList(contains("with requested as"),eq("WORKORDER_WRITE,REPORT_MANAGE"),eq(30L),eq(20L),eq(5L))).thenReturn(List.of());
        assertThrows(ResponseStatusException.class,()->controller.checkWorkOrderOperation("workorder",key,scope("WORKORDER_CREATE_FROM_REPORT"),actor));
        verify(db).queryForList(contains("om.role='TECHNICIAN'"),eq(20L),eq(5L),eq(30L),eq(30L));
        verify(db).queryForList(contains("with requested as"),eq("WORKORDER_WRITE,REPORT_MANAGE"),eq(30L),eq(20L),eq(5L));
        verifyNoMoreInteractions(db);
    }
    @Test void technicianCanStillCreateAndSelfAssign(){
        when(db.queryForList(contains("om.role='TECHNICIAN'"),eq(20L),eq(5L),eq(30L),eq(30L))).thenReturn(List.of(Map.of("id",6L,"kind","BUILDING")));
        for(String op:List.of("WORKORDER_CREATE","WORKORDER_CREATE_FROM_REPORT","WORKORDER_READ")){
            var response=controller.checkWorkOrderOperation("workorder",key,scope(op),actor);
            assertEquals("TECHNICIAN",((Map<?,?>)response.getBody().get("data")).get("role"));
        }
        verify(db,never()).queryForList(contains("with requested as"),any(),any(),any(),any());
    }
    @Test void adminListCannotUseTechnicianRoute(){
        when(db.queryForList(contains("with requested as"),eq("WORKORDER_READ"),eq(30L),eq(20L),eq(5L))).thenReturn(List.of());
        assertThrows(ResponseStatusException.class,()->controller.checkWorkOrderOperation("workorder",key,scope("WORKORDER_ADMIN_READ"),actor));
        verify(db,never()).queryForList(contains("om.role='TECHNICIAN'"),any(),any(),any(),any());
    }
    @Test void directCreateDoesNotRequireReportGrant(){
        when(db.queryForList(contains("om.role='TECHNICIAN'"),eq(20L),eq(5L),eq(30L),eq(30L))).thenReturn(List.of());
        when(db.queryForList(contains("with requested as"),eq("WORKORDER_WRITE"),eq(30L),eq(20L),eq(5L))).thenReturn(List.of(Map.of("membership_id",6L,"kind","BUILDING","is_owner",true)));
        assertEquals(true,controller.checkWorkOrderOperation("workorder",key,scope("WORKORDER_CREATE"),actor).getBody().get("success"));
    }
    @Test void wrongServiceOrUnmigratedOperationDeniedBeforeDb(){
        assertThrows(ResponseStatusException.class,()->controller.checkWorkOrderOperation("asset",key,scope("WORKORDER_READ"),actor));
        assertThrows(ResponseStatusException.class,()->controller.checkWorkOrderOperation("workorder",key,scope("WORKORDER_ASSIGN"),actor));
        verifyNoInteractions(db);
    }
}
