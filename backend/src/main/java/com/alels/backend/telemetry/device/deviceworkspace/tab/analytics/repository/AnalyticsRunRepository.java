package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import com.alels.backend.telemetry.device.repository.TelemetryDeviceRepository.DeviceAccess;

@Repository
public class AnalyticsRunRepository {
    public record Entry(UUID id, Instant from, Instant to, Instant createdAt) {}
    private final JdbcTemplate jdbc;

    public AnalyticsRunRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void save(UUID id, DeviceAccess device, Long user, Instant from, Instant to, String snapshot) {
        jdbc.update("""
            INSERT INTO analytics_runs(id,company_id,device_id,imei,user_id,period_start,period_end,snapshot)
            VALUES (?,?,?,?,?,?,?,CAST(? AS jsonb))
            """, id, device.companyId(), device.id(), device.imei(), user, Timestamp.from(from), Timestamp.from(to), snapshot);
    }

    public List<Entry> list(DeviceAccess device, Long user) {
        return jdbc.query("""
            SELECT id,period_start,period_end,created_at FROM analytics_runs
            WHERE company_id=? AND device_id=? AND imei=? AND user_id=?
            ORDER BY created_at DESC,id DESC LIMIT 50
            """, (rs, row) -> new Entry(rs.getObject(1, UUID.class), rs.getTimestamp(2).toInstant(),
                rs.getTimestamp(3).toInstant(), rs.getTimestamp(4).toInstant()),
            device.companyId(), device.id(), device.imei(), user);
    }

    public List<String> get(DeviceAccess device, Long user, UUID id) {
        return jdbc.query("""
            SELECT snapshot::text FROM analytics_runs
            WHERE company_id=? AND device_id=? AND imei=? AND user_id=? AND id=?
            """, (rs, row) -> rs.getString(1), device.companyId(), device.id(), device.imei(), user, id);
    }
}
