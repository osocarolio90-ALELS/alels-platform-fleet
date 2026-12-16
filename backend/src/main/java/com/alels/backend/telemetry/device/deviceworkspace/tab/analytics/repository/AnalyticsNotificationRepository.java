package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AnalyticsNotificationRepository {
    private final JdbcTemplate jdbc;
    public AnalyticsNotificationRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Notification(long id, String eventCreatedAt, String occurredAt, String severity,
                               String title, String message, String readAt) {}

    public List<Notification> list(Long company, Long device, String imei, Long user, int limit) {
        return jdbc.query("""
            SELECT e.id,e.created_at,e.occurred_at,e.severity,e.title,e.message,r.read_at
            FROM telemetry_events e
            LEFT JOIN analytics_notification_reads r
              ON r.user_id=? AND r.company_id=? AND r.device_id=?
             AND r.event_created_at=e.created_at AND r.event_id=e.id
            WHERE e.company_id=? AND e.device_id=? AND e.imei=?
              AND UPPER(e.severity) IN ('WARNING','URGENT')
            ORDER BY e.occurred_at DESC,e.id DESC LIMIT ?
            """, (rs, row) -> {
                var readAt = rs.getTimestamp("read_at");
                return new Notification(rs.getLong("id"), rs.getTimestamp("created_at").toInstant().toString(),
                        rs.getTimestamp("occurred_at").toInstant().toString(), rs.getString("severity"),
                        rs.getString("title"), rs.getString("message"),
                        readAt == null ? null : readAt.toInstant().toString());
            }, user, company, device, company, device, imei, limit);
    }

    public long unreadCount(Long company, Long device, String imei, Long user) {
        Long count = jdbc.queryForObject("""
            SELECT COUNT(*) FROM telemetry_events e
            WHERE e.company_id=? AND e.device_id=? AND e.imei=?
              AND UPPER(e.severity) IN ('WARNING','URGENT')
              AND NOT EXISTS (SELECT 1 FROM analytics_notification_reads r
                  WHERE r.user_id=? AND r.company_id=? AND r.device_id=?
                    AND r.event_created_at=e.created_at AND r.event_id=e.id)
            """, Long.class, company, device, imei, user, company, device);
        return count == null ? 0 : count;
    }

    public void markRead(Long company, Long device, String imei, Long user, long eventId, Instant createdAt) {
        jdbc.update("""
            INSERT INTO analytics_notification_reads(user_id,company_id,device_id,event_id,event_created_at)
            SELECT ?,e.company_id,e.device_id,e.id,e.created_at FROM telemetry_events e
            WHERE e.company_id=? AND e.device_id=? AND e.imei=?
              AND e.id=? AND e.created_at=? AND UPPER(e.severity) IN ('WARNING','URGENT')
            ON CONFLICT (user_id,event_created_at,event_id) DO NOTHING
            """, user, company, device, imei, eventId, Timestamp.from(createdAt));
    }

    public int markAllRead(Long company, Long device, String imei, Long user) {
        return jdbc.update("""
            INSERT INTO analytics_notification_reads(user_id,company_id,device_id,event_id,event_created_at)
            SELECT ?,e.company_id,e.device_id,e.id,e.created_at FROM telemetry_events e
            WHERE e.company_id=? AND e.device_id=? AND e.imei=?
              AND UPPER(e.severity) IN ('WARNING','URGENT')
            ON CONFLICT (user_id,event_created_at,event_id) DO NOTHING
            """, user, company, device, imei);
    }
}
