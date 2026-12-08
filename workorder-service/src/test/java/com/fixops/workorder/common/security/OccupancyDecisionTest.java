package com.fixops.workorder.common.security;
import com.fixops.workorder.common.security.dto.AuthorizationDecision;
import com.fixops.workorder.common.security.domain.MemberRole;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class OccupancyDecisionTest {
 @Test void currentOccupantCannotOwnPreviousOrUnversionedReport(){
  var d=new AuthorizationDecision(1L,2L,3L,MemberRole.USER,true,"HOUSEHOLD",2L);
  assertTrue(d.ownsOccupancy(2L));assertFalse(d.ownsOccupancy(1L));assertFalse(d.ownsOccupancy(null));
 }
 @Test void personalAndMalformedScopesFailClosed(){
  var p=new AuthorizationDecision(1L,2L,3L,MemberRole.USER,true);
  assertTrue(p.ownsOccupancy(null));assertFalse(p.ownsOccupancy(1L));
  assertFalse(new AuthorizationDecision(1L,2L,3L,MemberRole.USER,true,"HOUSEHOLD",null).validOccupancy());
  assertFalse(new AuthorizationDecision(1L,2L,3L,MemberRole.ADMIN,true,"HOUSEHOLD",1L).validOccupancy());
 }
}
