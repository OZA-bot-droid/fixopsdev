package com.fixops.member.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import java.net.http.*;
import java.time.Duration;
import java.util.*;

@Component
public class KaptClient {
    private static final Logger log = LoggerFactory.getLogger(KaptClient.class);
    private static final String BASE = "https://apis.data.go.kr/1613000/";
    private final String key;
    private final JsonMapper mapper = JsonMapper.builder().build();
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public KaptClient(@Value("${fixops.kapt.service-key:}") String key) { this.key = key; }

    public record Complex(String kaptCode, String kaptName, String roadAddress) {}
    public record SearchItem(String kaptCode, String kaptName, String roadAddress, String bjdCode, String regionName) {}
    public record Search(List<SearchItem> items, int page, int totalCount) {}

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE");
    }
    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "INVALID_INPUT");
    }
    private static String value(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isMissingNode() || v.isNull() ? "" : v.asText("").trim();
    }
    private JsonNode call(String path, Map<String,String> params) {
        if (key.isBlank()) {
            log.warn("KAPT_SERVICE_KEY is not configured");
            throw unavailable();
        }
        try {
            var uri = UriComponentsBuilder.fromUriString(BASE + path)
                .queryParam("serviceKey", "{serviceKey}").queryParam("dataType", "JSON");
            var values = new HashMap<String,String>();
            values.put("serviceKey", key);
            params.forEach((k,v) -> { uri.queryParam(k, "{" + k + "}"); values.put(k,v); });
            var request = HttpRequest.newBuilder(uri.encode().buildAndExpand(values).toUri())
                .header("Accept", "application/json").timeout(Duration.ofSeconds(15)).GET().build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var stream = response.body()) {
                if (response.statusCode() != 200) {
                    log.warn("KAPT HTTP failure: path={}, status={}", path, response.statusCode());
                    throw unavailable();
                }
                byte[] bytes = stream.readNBytes(2 * 1024 * 1024 + 1);
                if (bytes.length > 2 * 1024 * 1024) {
                    log.warn("KAPT response exceeds size limit: path={}", path);
                    throw unavailable();
                }
                return parseBody(bytes, path);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.warn("KAPT request interrupted: path={}", path);
            throw unavailable();
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("KAPT request failed: path={}, type={}", path, ex.getClass().getSimpleName());
            throw unavailable();
        }
    }
    JsonNode parseBody(byte[] bytes, String path) {
        var response = mapper.readTree(bytes).path("response");
        String code = value(response.path("header"), "resultCode");
        if (!Set.of("00", "0000", "0").contains(code)) {
            log.warn("KAPT rejected response: path={}, resultCode={}", path,
                code.matches("[0-9]{1,8}") ? code : "missing-or-invalid");
            throw unavailable();
        }
        var body = response.path("body");
        if (!body.isObject()) {
            log.warn("KAPT missing body: path={}", path);
            throw unavailable();
        }
        return body;
    }
    public Search search(String region, String q, int page, int size) {
        if (region == null || !region.matches("[0-9]{2}|[0-9]{5}|[0-9]{10}")
            || page < 1 || size < 1 || size > 100 || q == null || q.length() > 100) throw invalid();
        String operation = switch (region.length()) {
            case 2 -> "getSidoAptList4"; case 5 -> "getSigunguAptList4"; default -> "getLegaldongAptList4";
        };
        String param = switch (region.length()) {
            case 2 -> "sidoCode"; case 5 -> "sigunguCode"; default -> "bjdCode";
        };
        return parseSearch(call("AptListService4/" + operation,
            Map.of(param, region, "pageNo", Integer.toString(page), "numOfRows", Integer.toString(size))), q, page);
    }
    Search parseSearch(JsonNode body, String q, int page) {
        int total;
        try {
            total = Integer.parseInt(value(body, "totalCount"));
            if (total < 0) throw new NumberFormatException();
        } catch (NumberFormatException ex) {
            log.warn("KAPT list has invalid totalCount");
            throw unavailable();
        }
        var items = body.path("items");
        if (!items.isArray()) {
            if (total == 0 && (items.isNull() || items.isMissingNode() || "".equals(items.asText()))) {
                return new Search(List.of(), page, total);
            }
            log.warn("KAPT list items is not an array");
            throw unavailable();
        }
        var list = new ArrayList<SearchItem>();
        for (JsonNode item : items) {
            String code = value(item, "kaptCode"), name = value(item, "kaptName");
            if (!code.isBlank() && !name.isBlank() && name.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))) {
                String regionName = String.join(" ", List.of(value(item,"as1"), value(item,"as2"), value(item,"as3"), value(item,"as4"))
                    .stream().filter(v -> !v.isBlank()).toList());
                list.add(new SearchItem(code, name, value(item,"doroJuso"), value(item,"bjdCode"), regionName));
            }
        }
        return new Search(List.copyOf(list), page, total);
    }
    public Optional<Complex> detail(String code) {
        if (code == null || !code.matches("A[0-9]{1,39}")) throw invalid();
        return parseDetail(call("AptBasisInfoServiceV5/getAphusBassInfoV5", Map.of("kaptCode", code)), code);
    }
    Optional<Complex> parseDetail(JsonNode body, String code) {
        var item = body.path("item");
        if (item.isMissingNode() || item.isNull()) return Optional.empty();
        if (!item.isObject()) {
            log.warn("KAPT detail item is not an object");
            throw unavailable();
        }
        String actual = value(item,"kaptCode");
        if (actual.isBlank()) return Optional.empty();
        String name = value(item,"kaptName"), address = value(item,"doroJuso");
        if (!code.equals(actual) || name.isBlank() || name.length() > 200 || address.length() > 500) {
            log.warn("KAPT detail identity or field validation failed");
            throw unavailable();
        }
        if (address.isBlank()) return Optional.empty();
        return Optional.of(new Complex(actual,name,address));
    }
}
