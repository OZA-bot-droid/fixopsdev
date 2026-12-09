package com.fixops.workorder.workorder.service;
import com.fixops.workorder.common.security.service.MemberAuthorizationService;
import com.fixops.workorder.common.response.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
class AdminStatisticsServiceTest {
 @Test void invalidScopeNeverQueries(){
  var db=mock(JdbcTemplate.class);var auth=mock(MemberAuthorizationService.class);var service=new AdminStatisticsService(db,auth);
  assertThrows(BusinessException.class,()->service.read("Bearer test",1L,0L,30));
  assertThrows(BusinessException.class,()->service.read("Bearer test",1L,null,365));
  verifyNoInteractions(db,auth);
 }
 @Test void missingAuthorizationNeverQueries(){
  var db=mock(JdbcTemplate.class);var auth=mock(MemberAuthorizationService.class);var service=new AdminStatisticsService(db,auth);
  assertThrows(BusinessException.class,()->service.read("Bearer test",1L,2L,30));
  verify(auth).requireWorkOrderOperation("Bearer test",1L,2L,"STATISTICS_READ");
  verifyNoInteractions(db);
 }
}
