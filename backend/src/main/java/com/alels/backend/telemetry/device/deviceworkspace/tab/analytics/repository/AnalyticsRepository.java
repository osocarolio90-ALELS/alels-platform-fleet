package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
@Repository
public class AnalyticsRepository {
 private final JdbcTemplate jdbc;
 public AnalyticsRepository(JdbcTemplate jdbc){this.jdbc=jdbc;}
 public record Point(String time,Double value){}
 public record Coverage(String first, String last, long samples){}
 public record Parameter(String selector, String fieldCode, String label, String sourceIoId, String unit,
                         long samples, String first, String last){}

 public Coverage coverage(Long company, String imei) {
     return jdbc.queryForObject("""
         SELECT MIN(t.device_time) AS first, MAX(t.device_time) AS last, COUNT(*) AS samples
         FROM telemetry t
         WHERE t.imei=? AND t.device_time IS NOT NULL AND t.parse_status='VALID' AND t.ingestion_status='VALID'
           AND EXISTS (SELECT 1 FROM telemetry_normalized n
                       WHERE n.telemetry_id=t.id AND n.imei=t.imei
                         AND COALESCE(n.company_id,(SELECT d.company_id FROM devices d WHERE d.imei=t.imei AND d.deleted_at IS NULL))=?
                         AND n.numeric_value IS NOT NULL)
         """, (rs, row) -> new Coverage(iso(rs.getTimestamp("first")), iso(rs.getTimestamp("last")), rs.getLong("samples")),
         imei, company);
 }

 public List<Parameter> parameters(Long company, String imei, Instant from, Instant to) {
     return jdbc.query("""
         SELECT n.field_code, COALESCE(MAX(NULLIF(n.field_name,'')),n.field_code) AS label,
                COALESCE(n.source_io_id,'') AS source, COALESCE(n.unit,'') AS unit,
                COUNT(DISTINCT t.device_time) AS samples, MIN(t.device_time) AS first, MAX(t.device_time) AS last
         FROM telemetry t JOIN telemetry_normalized n ON n.telemetry_id=t.id AND n.imei=t.imei
         JOIN devices d ON d.imei=t.imei AND d.deleted_at IS NULL
         WHERE COALESCE(n.company_id,d.company_id)=? AND t.imei=? AND t.device_time>=? AND t.device_time<?
           AND t.parse_status='VALID' AND t.ingestion_status='VALID' AND n.numeric_value IS NOT NULL
         GROUP BY n.field_code, COALESCE(n.source_io_id,''), COALESCE(n.unit,'')
         ORDER BY label, n.field_code, source, unit
         """, (rs, row) -> {
             String field = rs.getString("field_code"), source = rs.getString("source"), unit = rs.getString("unit");
             return new Parameter(field + "::io::" + source + "::unit::" + unit, field, rs.getString("label"),
                 source, unit, rs.getLong("samples"), iso(rs.getTimestamp("first")), iso(rs.getTimestamp("last")));
         }, company, imei, Timestamp.from(from), Timestamp.from(to));
 }

 private static String iso(Timestamp time) { return time == null ? null : time.toInstant().toString(); }
 public record Event(Long id,String time,String source,String code,String severity,String title,String message){}
 public List<Event> events(Long company,Long device,String imei,Instant from,Instant to){
 return jdbc.query("""
 SELECT id,occurred_at,event_source,event_code,severity,title,message
 FROM telemetry_events
 WHERE company_id=? AND device_id=? AND imei=? AND occurred_at>=? AND occurred_at<?
 ORDER BY occurred_at DESC,id DESC LIMIT 201
 """,(rs,i)->new Event(rs.getLong("id"),rs.getTimestamp("occurred_at").toInstant().toString(),
 rs.getString("event_source"),rs.getString("event_code"),rs.getString("severity"),
 rs.getString("title"),rs.getString("message")),company,device,imei,Timestamp.from(from),Timestamp.from(to));
 }
 public List<Point> history(Long company,String imei,Instant from,Instant to,String field,String source,String unit){
     return historyPage(company, imei, from, to, field, source, unit, 10001);
 }
 public List<Point> historyPage(Long company,String imei,Instant from,Instant to,String field,String source,String unit,int limit){
 return jdbc.query("""
 SELECT t.device_time AS occurred_at,
 CASE WHEN COUNT(DISTINCT n.numeric_value)=1 THEN MIN(n.numeric_value) ELSE NULL END AS value
 FROM telemetry_normalized n JOIN telemetry t ON t.id=n.telemetry_id AND t.imei=n.imei
 JOIN devices d ON d.imei=t.imei AND d.deleted_at IS NULL
 WHERE COALESCE(n.company_id,d.company_id)=? AND n.imei=? AND n.field_code=? AND COALESCE(n.source_io_id,'')=? AND COALESCE(n.unit,'')=?
 AND t.device_time>=? AND t.device_time<? AND t.parse_status='VALID' AND t.ingestion_status='VALID'
 GROUP BY t.device_time ORDER BY t.device_time LIMIT ?
 """,(rs,i)->{Double value=rs.getObject("value",Double.class);return new Point(rs.getTimestamp("occurred_at").toInstant().toString(),value!=null&&Double.isFinite(value)?value:null);},company,imei,field,source,unit,Timestamp.from(from),Timestamp.from(to),limit);
 }
}
