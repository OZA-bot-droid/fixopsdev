package com.fixops.member.service;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class KaptClientTest {
    private final KaptClient client = new KaptClient("test");
    @Test void parsesObservedListResponse() {
        var body = client.parseBody("""
            {"response":{"body":{"items":[{"kaptCode":"A10019883","kaptName":"역삼동월드메르디앙아파트","bjdCode":"1168010100","as1":"서울특별시","as2":"강남구","as3":"역삼동","as4":null}],"numOfRows":20,"pageNo":1,"totalCount":236},"header":{"resultCode":"00","resultMsg":"NORMAL SERVICE."}}}
            """.getBytes(StandardCharsets.UTF_8), "list");
        var result = client.parseSearch(body, "", 1);
        assertEquals(236, result.totalCount());
        assertEquals("서울특별시 강남구 역삼동", result.items().getFirst().regionName());
        assertEquals("", result.items().getFirst().roadAddress());
        assertEquals("1168010100", result.items().getFirst().bjdCode());
        assertTrue(client.parseSearch(body, "없는단지", 1).items().isEmpty());
    }
    @Test void parsesObservedDetailResponse() {
        var body = client.parseBody("""
            {"response":{"body":{"item":{"kaptCode":"A10019883","kaptName":"역삼동월드메르디앙아파트","doroJuso":"서울특별시 강남구 도곡로21길 15","zipcode":null}},"header":{"resultCode":"00"}}}
            """.getBytes(StandardCharsets.UTF_8), "detail");
        assertEquals("서울특별시 강남구 도곡로21길 15", client.parseDetail(body,"A10019883").orElseThrow().roadAddress());
        assertThrows(ResponseStatusException.class, () -> client.parseDetail(body,"A10020216"));
    }
    @Test void rejectsUpstreamError() {
        assertThrows(ResponseStatusException.class, () -> client.parseBody(
            "{\"response\":{\"header\":{\"resultCode\":\"30\"}}}".getBytes(StandardCharsets.UTF_8), "list"));
    }
}
