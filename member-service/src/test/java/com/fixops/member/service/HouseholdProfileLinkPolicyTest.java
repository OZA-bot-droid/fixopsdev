package com.fixops.member.service;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
class HouseholdProfileLinkPolicyTest {
    private HouseholdProfileLinkService.Request req(String state,String source,boolean confirmed){return new HouseholdProfileLinkService.Request("2",state,source,"3","70",confirmed);}
    @Test void permitsNoneAndConfirmedManual(){assertDoesNotThrow(()->HouseholdProfileLinkService.validate(req("ACTIVE","NONE",false)));assertDoesNotThrow(()->HouseholdProfileLinkService.validate(req("PENDING_ACTIVATION","MANUAL",true)));}
    @Test void rejectsUnconfirmedManual(){assertThrows(ResponseStatusException.class,()->HouseholdProfileLinkService.validate(req("ACTIVE","MANUAL",false)));}
    @Test void rejectsRosterAndVacant(){assertThrows(ResponseStatusException.class,()->HouseholdProfileLinkService.validate(req("ACTIVE","ROSTER",true)));assertThrows(ResponseStatusException.class,()->HouseholdProfileLinkService.validate(req("VACANT","NONE",false)));}
    @Test void rejectsZeroVersion(){assertThrows(ResponseStatusException.class,()->HouseholdProfileLinkService.validate(new HouseholdProfileLinkService.Request("0","ACTIVE","NONE","3","70",false)));}
}
