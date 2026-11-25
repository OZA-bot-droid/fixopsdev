package com.fixops.member.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;

@Service
public class KaptCatalogService {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;
    private final KaptClient kapt;
    public KaptCatalogService(JdbcTemplate db, TransactionTemplate tx, KaptClient kapt) {
        this.db = db; this.tx = tx; this.kapt = kapt;
    }

    public KaptClient.Search search(String region, String q, int page, int size) {
        kapt.listRequest(region, q, page, size); // reuse validation
        var local = tx.execute(status -> {
            // A single read transaction with a shared advisory lock prevents a concurrent replacement.
            db.queryForList("select pg_advisory_xact_lock_shared(60421, ?)", Integer.parseInt(region.substring(0,2)));
            Boolean ready = db.queryForObject("""
                select exists(select 1 from kapt_catalog_sync
                  where province_code=? and synced_at > now()-interval '7 days')
                """, Boolean.class, region.substring(0,2));
            if (!Boolean.TRUE.equals(ready)) return Optional.<KaptClient.Search>empty();
            String needle = KaptClient.normalizedName(q.trim());
            String prefix = region + "%";
            Integer total = db.queryForObject("""
                select count(*)::int from kapt_complex_catalog
                 where bjd_code like ? and strpos(normalized_name, ?) > 0
                """, Integer.class, prefix, needle);
            var rows = db.query("""
                select kapt_code,kapt_name,road_address,bjd_code,region_name
                  from kapt_complex_catalog
                 where bjd_code like ? and strpos(normalized_name, ?) > 0
                 order by kapt_name,kapt_code limit ? offset ?
                """, (rs,n) -> new KaptClient.SearchItem(rs.getString(1),rs.getString(2),
                    rs.getString(3),rs.getString(4),rs.getString(5)),
                prefix, needle, size, (page-1L)*size);
            return Optional.of(new KaptClient.Search(rows,page,total));
        });
        return local.orElseGet(() -> kapt.search(region,q,page,size));
    }

    // Network requests run outside DB transactions. Only a complete validated snapshot is published.
    public int synchronize(String province, Runnable beforeRequest) {
        if (!province.matches("[0-9]{2}")) throw new IllegalArgumentException("province");
        var rows = kapt.snapshotProvince(province, beforeRequest);
        for (var row : rows) {
            if (!row.bjdCode().matches("[0-9]{10}") || !row.bjdCode().startsWith(province)
                || !row.kaptCode().matches("A[0-9]{1,39}") || row.kaptName().isBlank()
                || row.kaptName().length()>200 || row.regionName().length()>500 || row.roadAddress().length()>500)
                throw new IllegalStateException("Invalid KAPT snapshot record");
        }
        if (rows.isEmpty()) throw new IllegalStateException("Refusing empty province snapshot");
        tx.executeWithoutResult(status -> {
            db.queryForList("select pg_advisory_xact_lock(60421, ?)", Integer.parseInt(province));
            db.update("delete from kapt_complex_catalog where bjd_code like ?", province+"%");
            db.batchUpdate("""
                insert into kapt_complex_catalog(kapt_code,kapt_name,normalized_name,bjd_code,region_name,road_address)
                values (?,?,?,?,?,?)
                
                """, rows, 500, (ps,row) -> {
                    ps.setString(1,row.kaptCode()); ps.setString(2,row.kaptName());
                    ps.setString(3,KaptClient.normalizedName(row.kaptName()));
                    ps.setString(4,row.bjdCode()); ps.setString(5,row.regionName()); ps.setString(6,row.roadAddress());
                });
            db.update("""
                insert into kapt_catalog_sync(province_code,synced_at,item_count) values (?,now(),?)
                on conflict(province_code) do update set synced_at=excluded.synced_at,item_count=excluded.item_count
                """,province,rows.size());
        });
        return rows.size();
    }
}
