package com.fixops.member.service;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class HouseholdAccountServiceTest {
 @Test void unauthorizedCannotGenerateOrIssue(){
  var db=mock(JdbcTemplate.class);var asset=mock(AssetUnitClient.class);var encoder=mock(PasswordEncoder.class);
  var service=new HouseholdAccountService(db,asset,encoder);
  assertEquals(403,assertThrows(ResponseStatusException.class,()->service.generate(1,2,3)).getStatusCode().value());
  assertEquals(403,assertThrows(ResponseStatusException.class,()->service.issue(1,2,3,4,new HouseholdAccountService.IssueRequest("0","VACANT","NONE",null,null))).getStatusCode().value());
  verifyNoInteractions(asset,encoder);
 }
 @Test void activationCodeIsHashed(){assertEquals(64,HouseholdAccountService.digest("sample").length());assertNotEquals("sample",HouseholdAccountService.digest("sample"));}
}
