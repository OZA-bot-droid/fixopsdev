package com.fixops.asset.location.service;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;

class BuildingRegisterClientTest {
    private final JsonMapper mapper=JsonMapper.builder().build();
    @Test void normalizesResidentialCodes(){
        var row=mapper.readTree("{\"mgmBldrgstPk\":\"123\",\"dongNm\":\"101동\",\"hoNm\":\"1001호\",\"mainPurpsCdNm\":\"공동주택\"}");
        var u=BuildingRegisterClient.residential(row).orElseThrow();
        assertEquals("101",u.buildingNo());
        assertEquals("1001",u.unitNo());
    }
    @Test void excludesCommercialAndMissingBuilding(){
        assertTrue(BuildingRegisterClient.residential(mapper.readTree("{\"mgmBldrgstPk\":\"1\",\"dongNm\":\"101동\",\"hoNm\":\"101호\",\"mainPurpsCdNm\":\"근린생활시설\"}")).isEmpty());
        assertTrue(BuildingRegisterClient.residential(mapper.readTree("{\"mgmBldrgstPk\":\"1\",\"hoNm\":\"101호\",\"mainPurpsCdNm\":\"공동주택\"}")).isEmpty());
    }
    @Test void requiresExactParcel(){
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->new BuildingRegisterClient.Parcel("11680","10100","0","0000","0000"));
    }
}
