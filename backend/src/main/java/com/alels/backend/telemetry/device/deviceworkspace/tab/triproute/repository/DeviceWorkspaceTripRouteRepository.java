package com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.repository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Objects;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Repository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.ParameterValue;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.TripEvent;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.TripLogRow;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.TripInstrumentSnapshot;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.DeleteDeviceHistoryResponse;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.InstrumentSourceProfile;

@Repository
public class DeviceWorkspaceTripRouteRepository {
    public static final int MAX_RANGE_POINTS = 50_000;
    public static final int MAX_DETAIL_POINTS = 10_000;
    private final JdbcTemplate jdbc;
    private static final ObjectMapper JSON = new ObjectMapper();

    public DeviceWorkspaceTripRouteRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public DeleteDeviceHistoryResponse deleteAllHistory(String imei, List<TimeWindow> ranges, Instant resetAt) {
        String values = String.join(",", ranges.stream().map(ignored -> "(?::timestamptz, ?::timestamptz)").toList());
        String sql = """
                WITH selected_ranges(from_at, to_at) AS (VALUES %s),
                deleted_telemetry AS (
                    DELETE FROM telemetry t
                    WHERE t.imei = ? AND EXISTS (
                        SELECT 1 FROM selected_ranges r
                        WHERE COALESCE(t.device_time, t.server_time) BETWEEN r.from_at AND r.to_at
                    )
                    RETURNING t.id, t.imei
                ),
                deleted_io AS (
                    DELETE FROM telemetry_io io USING deleted_telemetry t
                    WHERE io.imei = t.imei AND io.telemetry_id = t.id RETURNING 1
                ),
                deleted_normalized AS (
                    DELETE FROM telemetry_normalized n USING deleted_telemetry t
                    WHERE n.imei = t.imei AND n.telemetry_id = t.id RETURNING 1
                )
                SELECT (SELECT COUNT(*) FROM deleted_telemetry) AS telemetry_rows,
                       (SELECT COUNT(*) FROM deleted_io) AS io_rows,
                       (SELECT COUNT(*) FROM deleted_normalized) AS normalized_rows
                """.formatted(values);
        List<Object> args = selectedRangeArgs(ranges);
        args.add(imei);
        return jdbc.queryForObject(sql, (rs, row) -> new DeleteDeviceHistoryResponse(imei, resetAt.toString(),
                rs.getInt("telemetry_rows"), rs.getInt("io_rows"), rs.getInt("normalized_rows"),
                0, 0, 0, 0, 0), args.toArray());
    }

    public TimeWindow historyBounds(String imei) {
        return jdbc.queryForObject("""
                SELECT MIN(COALESCE(device_time,server_time)) AS first_at,
                       MAX(COALESCE(device_time,server_time)) AS last_at
                FROM telemetry WHERE imei=?
                """, (rs, row) -> {
            Timestamp first = rs.getTimestamp("first_at");
            return first == null ? null : new TimeWindow(first.toInstant(), rs.getTimestamp("last_at").toInstant());
        }, imei);
    }

    public void scanPoints(String imei, Instant from, Instant to, InstrumentSourceProfile profile, Consumer<TelemetryPoint> consumer) {
        SourceRef speed = sourceRef(profile == null ? "__gps_speed__" : cleanSource(profile.speedSource(), "__gps_speed__"));
        SourceRef level = sourceRef(profile == null ? "fuel_level" : cleanSource(profile.levelSource(), "fuel_level"));
        SourceRef consumption = sourceRef(profile == null ? "" : cleanSource(profile.consumptionSource(), ""));
        SourceRef odometer = sourceRef(profile == null ? "" : cleanSource(profile.odometerSource(), ""));
        String consumptionUnit = sourceUnit(imei, consumption.selector());
        boolean consumptionRate = isRateUnit(consumptionUnit);
        double consumptionFactor = consumptionRate ? rateToLitersPerHourFactor(consumptionUnit) : volumeToLitersFactor(consumptionUnit);
        String sql = """
                SELECT t.id, COALESCE(t.device_time, t.server_time) AS occurred_at, t.server_time AS received_at,
                       t.latitude, t.longitude,
                       COALESCE(MAX(CASE WHEN ? <> '__gps_speed__' AND n.field_code = ? AND (? = '' OR COALESCE(n.source_io_id,'') = ?) THEN CASE WHEN LOWER(COALESCE(n.unit,'')) IN ('mph','mi/h') THEN n.numeric_value*1.609344 WHEN LOWER(COALESCE(n.unit,'')) IN ('m/s','mps') THEN n.numeric_value*3.6 ELSE n.numeric_value END END), t.speed) AS speed,
                       t.angle, t.altitude, t.satellites, t.hdop, t.protocol, t.channel, t.driver_name, t.vehicle_status,
                       MAX(CASE WHEN n.field_code = 'ignition' THEN CASE WHEN n.boolean_value IS NOT NULL THEN CASE WHEN n.boolean_value THEN 1.0 ELSE 0.0 END ELSE n.numeric_value END END) AS ignition,
                       MAX(CASE WHEN n.field_code = 'movement' THEN CASE WHEN n.boolean_value IS NOT NULL THEN CASE WHEN n.boolean_value THEN 1.0 ELSE 0.0 END ELSE n.numeric_value END END) AS movement,
                       MAX(CASE WHEN n.field_code = ? AND (? = '' OR COALESCE(n.source_io_id,'') = ?) THEN n.numeric_value END) AS fuel_level,
                       MAX(CASE WHEN ? AND n.field_code = ? AND (? = '' OR COALESCE(n.source_io_id,'') = ?) THEN n.numeric_value * ? END) AS fuel_rate,
                       MAX(CASE WHEN NOT ? AND ? <> '' AND n.field_code = ? AND (? = '' OR COALESCE(n.source_io_id,'') = ?) THEN n.numeric_value * ? END) AS fuel_used,
                       MAX(CASE WHEN ? <> '' AND n.field_code = ? AND (? = '' OR COALESCE(n.source_io_id,'') = ?) THEN CASE WHEN LOWER(COALESCE(n.unit,'')) IN ('m','meter','meters') THEN n.numeric_value/1000.0 WHEN LOWER(COALESCE(n.unit,'')) IN ('mi','mile','miles') THEN n.numeric_value*1.609344 ELSE n.numeric_value END END) AS odometer
                FROM telemetry t LEFT JOIN telemetry_normalized n ON n.telemetry_id=t.id AND n.imei=t.imei
                WHERE t.imei=? AND COALESCE(t.device_time,t.server_time) BETWEEN ? AND ?
                GROUP BY t.id,t.server_time,t.device_time,t.latitude,t.longitude,t.speed,t.angle,t.altitude,t.satellites,t.hdop,t.protocol,t.channel,t.driver_name,t.vehicle_status
                ORDER BY occurred_at,t.id
                """;
        jdbc.query(connection -> {
            PreparedStatement st=connection.prepareStatement(sql,ResultSet.TYPE_FORWARD_ONLY,ResultSet.CONCUR_READ_ONLY);
            st.setFetchSize(2_000);int i=1;
            st.setString(i++,speed.fieldCode());st.setString(i++,speed.fieldCode());st.setString(i++,speed.sourceIoId());st.setString(i++,speed.sourceIoId());
            st.setString(i++,level.fieldCode());st.setString(i++,level.sourceIoId());st.setString(i++,level.sourceIoId());
            st.setBoolean(i++,consumptionRate);st.setString(i++,consumption.fieldCode());st.setString(i++,consumption.sourceIoId());st.setString(i++,consumption.sourceIoId());st.setDouble(i++,consumptionFactor);
            st.setBoolean(i++,consumptionRate);st.setString(i++,consumption.fieldCode());st.setString(i++,consumption.fieldCode());st.setString(i++,consumption.sourceIoId());st.setString(i++,consumption.sourceIoId());st.setDouble(i++,consumptionFactor);
            st.setString(i++,odometer.fieldCode());st.setString(i++,odometer.fieldCode());st.setString(i++,odometer.sourceIoId());st.setString(i++,odometer.sourceIoId());
            st.setString(i++,imei);st.setTimestamp(i++,Timestamp.from(from));st.setTimestamp(i,Timestamp.from(to));return st;
        },(RowCallbackHandler)rs->consumer.accept(point(rs)));
    }

    public String sourceUnit(String imei,String selector){
        SourceRef source=sourceRef(selector);
        if(source.fieldCode().isBlank()||source.fieldCode().startsWith("__"))return null;
        String sql=source.sourceIoId().isBlank()
                ? "SELECT unit FROM telemetry_normalized WHERE imei=? AND field_code=? AND unit IS NOT NULL AND unit<>'' ORDER BY telemetry_id DESC LIMIT 1"
                : "SELECT unit FROM telemetry_normalized WHERE imei=? AND field_code=? AND source_io_id=? AND unit IS NOT NULL AND unit<>'' ORDER BY telemetry_id DESC LIMIT 1";
        List<String> rows=source.sourceIoId().isBlank()
                ? jdbc.query(sql,(rs,n)->rs.getString(1),imei,source.fieldCode())
                : jdbc.query(sql,(rs,n)->rs.getString(1),imei,source.fieldCode(),source.sourceIoId());
        return rows.isEmpty()?null:rows.getFirst();
    }
    private static boolean isRateUnit(String unit){String u=unit==null?"":unit.trim().toLowerCase();return u.contains("/h")||u.contains("per hour")||u.contains("/min")||u.contains("per min")||u.contains("/s")||u.contains("per sec");}
    private static double volumeToLitersFactor(String unit){String u=unit==null?"":unit.trim().toLowerCase();if(u.contains("ml"))return 0.001;if(u.contains("gal"))return 3.785411784;return 1.0;}
    private static double rateToLitersPerHourFactor(String unit){String u=unit==null?"":unit.trim().toLowerCase();double factor=volumeToLitersFactor(unit);if(u.contains("/min")||u.contains("per min"))factor*=60.0;else if(u.contains("/s")||u.contains("per sec"))factor*=3600.0;return factor;}
    private static String cleanSource(String value,String fallback){return value==null||value.isBlank()?fallback:value.trim();}
    private static SourceRef sourceRef(String selector){String value=selector==null?"":selector.trim();int split=value.indexOf("::io::");if(split<0)return new SourceRef(value,"");return new SourceRef(value.substring(0,split),value.substring(split+6));}
    private record SourceRef(String fieldCode,String sourceIoId){String selector(){return sourceIoId==null||sourceIoId.isBlank()?fieldCode:fieldCode+"::io::"+sourceIoId;}}

    public void scanSelectedRoutePoints(String imei, List<RouteWindow> ranges, BiConsumer<String, TelemetryPoint> consumer) {
        if (ranges == null || ranges.isEmpty()) return;
        String values = String.join(",", ranges.stream()
                .map(ignored -> "(?::integer, ?::text, ?::timestamptz, ?::timestamptz)")
                .toList());
        String sql = """
                WITH selected_ranges(range_order, trip_id, from_at, to_at) AS (VALUES %s)
                SELECT r.range_order, r.trip_id, t.id,
                       COALESCE(t.device_time, t.server_time) AS occurred_at,
                       t.server_time AS received_at, t.latitude, t.longitude, t.speed, t.angle,
                       t.altitude, t.satellites, t.hdop, t.protocol, t.channel, t.driver_name,
                       t.vehicle_status, NULL::double precision AS ignition, NULL::double precision AS movement,
                       NULL::double precision AS fuel_level, NULL::double precision AS fuel_rate,
                       NULL::double precision AS fuel_used
                FROM selected_ranges r
                JOIN telemetry t
                  ON t.imei = ?
                 AND COALESCE(t.device_time, t.server_time) BETWEEN r.from_at AND r.to_at
                WHERE t.latitude BETWEEN -90 AND 90
                  AND t.longitude BETWEEN -180 AND 180
                  AND NOT (t.latitude = 0 AND t.longitude = 0)
                ORDER BY r.range_order, occurred_at, t.id
                """.formatted(values);
        jdbc.query(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    sql, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY);
            statement.setFetchSize(2_000);
            int index = 1;
            for (int rangeIndex = 0; rangeIndex < ranges.size(); rangeIndex++) {
                RouteWindow range = ranges.get(rangeIndex);
                statement.setInt(index++, rangeIndex);
                statement.setString(index++, range.tripId());
                statement.setTimestamp(index++, Timestamp.from(range.from()));
                statement.setTimestamp(index++, Timestamp.from(range.to()));
            }
            statement.setString(index, imei);
            return statement;
        }, (RowCallbackHandler) rs -> consumer.accept(rs.getString("trip_id"), point(rs)));
    }

    public List<TelemetryPoint> playbackPointsByIds(String imei, List<Long> telemetryIds) {
        if (telemetryIds == null || telemetryIds.isEmpty()) return List.of();
        List<TelemetryPoint> result = new ArrayList<>();
        final int chunkSize = 4_000;
        for (int offset = 0; offset < telemetryIds.size(); offset += chunkSize) {
            List<Long> chunk = telemetryIds.subList(offset, Math.min(telemetryIds.size(), offset + chunkSize));
            String placeholders = String.join(",", chunk.stream().map(ignored -> "?").toList());
            String sql = """
                    SELECT t.id, COALESCE(t.device_time, t.server_time) AS occurred_at, t.server_time AS received_at,
                           t.latitude, t.longitude, t.speed, t.angle, t.altitude, t.satellites,
                           t.hdop, t.protocol, t.channel, t.driver_name, t.vehicle_status,
                           NULL::double precision AS ignition, NULL::double precision AS movement,
                           NULL::double precision AS fuel_level, NULL::double precision AS fuel_rate,
                           NULL::double precision AS fuel_used
                    FROM telemetry t
                    WHERE t.imei = ? AND t.id IN (%s)
                    ORDER BY occurred_at, t.id
                    """.formatted(placeholders);
            List<Object> args = new ArrayList<>();
            args.add(imei);
            args.addAll(chunk);
            result.addAll(jdbc.query(Objects.requireNonNull(sql), (rs, rowNum) -> point(rs), args.toArray()));
        }
        result.sort((a, b) -> {
            int time = a.occurredAt().compareTo(b.occurredAt());
            return time != 0 ? time : a.id().compareTo(b.id());
        });
        return result;
    }

    public List<TelemetryPoint> detailPoints(String imei, Instant from, Instant to, InstrumentSourceProfile profile) {
        List<TelemetryPoint> rows=new ArrayList<>();
        scanPoints(imei,from,to,profile,p->{if(rows.size()<=MAX_DETAIL_POINTS)rows.add(p);});
        return rows;
    }

    public List<TelemetryPoint> logPoints(String imei, Instant from, Instant to,
                                          Instant beforeTime, Long beforeId, int limit) {
        boolean hasCursor = beforeTime != null && beforeId != null;
        String cursor = hasCursor ? """
                  AND (t.server_time < ? OR (t.server_time = ? AND t.id < ?))
                """ : "";
        String sql = """
                SELECT t.id, COALESCE(t.device_time, t.server_time) AS occurred_at, t.server_time AS received_at,
                       t.latitude, t.longitude, t.speed, t.angle, t.altitude, t.satellites,
                       t.hdop, t.protocol, t.channel, t.driver_name, t.vehicle_status,
                       NULL::double precision AS ignition, NULL::double precision AS movement,
                       NULL::double precision AS fuel_level, NULL::double precision AS fuel_rate,
                       NULL::double precision AS fuel_used
                FROM telemetry t
                WHERE t.imei = ? AND (t.server_time BETWEEN ? AND ? OR t.device_time BETWEEN ? AND ?)
                %s
                ORDER BY received_at DESC, t.id DESC LIMIT ?
                """.formatted(cursor);
        List<Object> args = new ArrayList<>();
        args.add(imei);
        args.add(Timestamp.from(from));
        args.add(Timestamp.from(to));
        args.add(Timestamp.from(from));
        args.add(Timestamp.from(to));
        if (hasCursor) {
            args.add(Timestamp.from(beforeTime));
            args.add(Timestamp.from(beforeTime));
            args.add(beforeId);
        }
        args.add(limit);
        return jdbc.query(Objects.requireNonNull(sql), (rs, rowNum) -> point(rs), args.toArray());
    }


    public List<TelemetryPoint> selectedLogPoints(String imei, List<TimeWindow> ranges, int page, int size) {
        String values = String.join(",", ranges.stream().map(ignored -> "(?::timestamptz, ?::timestamptz)").toList());
        String sql = """
                WITH selected_ranges(from_at, to_at) AS (VALUES %s)
                SELECT t.id, COALESCE(t.device_time, t.server_time) AS occurred_at, t.server_time AS received_at,
                       t.latitude, t.longitude, t.speed, t.angle, t.altitude, t.satellites,
                       t.hdop, t.protocol, t.channel, t.driver_name, t.vehicle_status,
                       NULL::double precision AS ignition, NULL::double precision AS movement,
                       NULL::double precision AS fuel_level, NULL::double precision AS fuel_rate,
                       NULL::double precision AS fuel_used
                FROM telemetry t
                WHERE t.imei = ?
                  AND EXISTS (
                      SELECT 1 FROM selected_ranges r
                      WHERE COALESCE(t.device_time, t.server_time) BETWEEN r.from_at AND r.to_at
                  )
                ORDER BY occurred_at DESC, received_at DESC, t.id DESC
                LIMIT ? OFFSET ?
                """.formatted(values);
        List<Object> args = selectedRangeArgs(ranges);
        args.add(imei);
        args.add(size);
        args.add((long) page * size);
        return jdbc.query(Objects.requireNonNull(sql), (rs, rowNum) -> point(rs), args.toArray());
    }

    public long selectedLogCount(String imei, List<TimeWindow> ranges) {
        String values = String.join(",", ranges.stream().map(ignored -> "(?::timestamptz, ?::timestamptz)").toList());
        String sql = """
                WITH selected_ranges(from_at, to_at) AS (VALUES %s)
                SELECT COUNT(*)
                FROM telemetry t
                WHERE t.imei = ?
                  AND EXISTS (
                      SELECT 1 FROM selected_ranges r
                      WHERE COALESCE(t.device_time, t.server_time) BETWEEN r.from_at AND r.to_at
                  )
                """.formatted(values);
        List<Object> args = selectedRangeArgs(ranges);
        args.add(imei);
        Long count = jdbc.queryForObject(Objects.requireNonNull(sql), Long.class, args.toArray());
        return count == null ? 0L : count;
    }

    public Long latestSelectedTelemetryId(String imei, List<TimeWindow> ranges) {
        String values = String.join(",", ranges.stream().map(ignored -> "(?::timestamptz, ?::timestamptz)").toList());
        String sql = """
                WITH selected_ranges(from_at, to_at) AS (VALUES %s)
                SELECT MAX(t.id)
                FROM telemetry t
                WHERE t.imei = ?
                  AND EXISTS (
                      SELECT 1 FROM selected_ranges r
                      WHERE COALESCE(t.device_time, t.server_time) BETWEEN r.from_at AND r.to_at
                  )
                """.formatted(values);
        List<Object> args = selectedRangeArgs(ranges);
        args.add(imei);
        return jdbc.queryForObject(Objects.requireNonNull(sql), Long.class, args.toArray());
    }

    private List<Object> selectedRangeArgs(List<TimeWindow> ranges) {
        List<Object> args = new ArrayList<>(ranges.size() * 2 + 3);
        for (TimeWindow range : ranges) {
            args.add(Timestamp.from(range.from()));
            args.add(Timestamp.from(range.to()));
        }
        return args;
    }


    public Optional<EnergyCostProfile> vehicleEnergyCostProfile(Long deviceId, Long companyId) {
        List<EnergyCostProfile> profiles = jdbc.query("""
                SELECT COALESCE(NULLIF(cep.price_energy, 0),
                                NULLIF(v.energy_price_snapshot, 0),
                                NULLIF(erp.reference_price_country, 0),
                                NULLIF(erp.reference_price_country_idr, 0)) AS unit_price,
                       COALESCE(NULLIF(cep.currency, ''), NULLIF(v.energy_currency, ''),
                                NULLIF(erp.currency, ''), 'IDR') AS currency
                FROM vehicle_device_assignments assignment
                JOIN vehicles v ON v.id = assignment.vehicle_id
                               AND v.company_id = ?
                               AND v.deleted_at IS NULL
                LEFT JOIN energy_types et
                       ON et.id = v.energy_id
                       OR (v.energy_id IS NULL AND et.energy_code = v.energy_code)
                LEFT JOIN company_energy_prices cep
                       ON cep.company_id = assignment.company_id
                      AND cep.energy_id = et.id
                      AND cep.country_code = COALESCE(NULLIF(v.country_code, ''), 'ID')
                LEFT JOIN energy_reference_prices erp
                       ON erp.energy_id = et.id
                      AND erp.country_code = COALESCE(NULLIF(v.country_code, ''), 'ID')
                WHERE assignment.device_id = ?
                  AND assignment.company_id = ?
                  AND assignment.assignment_status = 'ACTIVE'
                  AND assignment.deleted_at IS NULL
                ORDER BY assignment.assigned_at DESC
                LIMIT 1
                """, (rs, rowNum) -> {
                    java.math.BigDecimal unitPrice = rs.getBigDecimal("unit_price");
                    return new EnergyCostProfile(
                            unitPrice == null ? null : unitPrice.doubleValue(),
                            rs.getString("currency")
                    );
                }, companyId, deviceId, companyId);
        return profiles.stream().findFirst().filter(profile -> profile.unitPrice() != null && profile.unitPrice() > 0);
    }

    public String vehicleEnergyGroup(Long deviceId, Long companyId) {
        List<String> groups = jdbc.query("""
                SELECT UPPER(COALESCE(NULLIF(et.energy_group, ''),
                           CASE WHEN UPPER(COALESCE(v.energy_code, '')) LIKE 'ELECTRIC%' THEN 'ELECTRIC'
                                WHEN UPPER(COALESCE(v.energy_code, '')) IN ('CNG', 'LNG', 'LPG_AUTOGAS') THEN 'GAS'
                                ELSE 'FUEL' END)) AS energy_group
                FROM vehicle_device_assignments assignment
                JOIN vehicles v ON v.id = assignment.vehicle_id AND v.deleted_at IS NULL
                LEFT JOIN energy_types et ON et.energy_code = v.energy_code
                WHERE assignment.device_id = ?
                  AND assignment.company_id = ?
                  AND v.company_id = ?
                  AND assignment.assignment_status = 'ACTIVE'
                  AND assignment.deleted_at IS NULL
                ORDER BY assignment.assigned_at DESC
                LIMIT 1
                """, (rs, rowNum) -> rs.getString("energy_group"), deviceId, companyId, companyId);
        return groups.isEmpty() || groups.getFirst() == null || groups.getFirst().isBlank() ? "FUEL" : groups.getFirst();
    }


    public Map<Long, TripInstrumentSnapshot> instrumentSnapshots(String imei, Instant from, Instant to) {
        Map<Long, InstrumentAccumulator> values = new LinkedHashMap<>();
        jdbc.query("""
                SELECT n.telemetry_id, n.field_code, n.numeric_value, n.unit
                FROM telemetry_normalized n
                JOIN telemetry t ON t.id = n.telemetry_id AND t.imei = n.imei
                WHERE n.imei = ?
                  AND COALESCE(t.device_time, t.server_time) BETWEEN ? AND ?
                  AND n.field_code IN (
                      'engine_rpm', 'fuel_level', 'fuel_rate', 'fuel_used',
                      'battery_soc', 'high_voltage_battery_voltage', 'high_voltage_battery_current'
                  )
                  AND n.numeric_value IS NOT NULL
                ORDER BY n.telemetry_id, n.id
                """, (RowCallbackHandler) rs -> {
            InstrumentAccumulator item = values.computeIfAbsent(rs.getLong("telemetry_id"), ignored -> new InstrumentAccumulator());
            item.acceptNormalized(rs.getString("field_code"), nullableDouble(rs, "numeric_value"), rs.getString("unit"));
        }, imei, Timestamp.from(from), Timestamp.from(to));

        jdbc.query("""
                SELECT i.telemetry_id, LOWER(COALESCE(i.io_name, '')) AS io_name,
                       COALESCE(i.real_value, i.numeric_value) AS numeric_value, i.unit
                FROM telemetry_io i
                JOIN telemetry t ON t.id = i.telemetry_id AND t.imei = i.imei
                WHERE i.imei = ?
                  AND COALESCE(t.device_time, t.server_time) BETWEEN ? AND ?
                  AND COALESCE(i.real_value, i.numeric_value) IS NOT NULL
                  AND (
                      LOWER(COALESCE(i.io_name, '')) IN ('engine rpm', 'engine speed', 'fuel level', 'fuel level percent',
                                                        'fuel rate', 'fuel consumption', 'generic state of charge',
                                                        'battery level percent', 'cng level', 'cng used', 'lpg level', 'lpg used')
                      OR LOWER(COALESCE(i.io_name, '')) LIKE '%gas%pressure%'
                      OR LOWER(COALESCE(i.io_name, '')) LIKE '%battery%power%'
                  )
                ORDER BY i.telemetry_id, i.id
                """, (RowCallbackHandler) rs -> {
            InstrumentAccumulator item = values.computeIfAbsent(rs.getLong("telemetry_id"), ignored -> new InstrumentAccumulator());
            item.acceptIo(rs.getString("io_name"), nullableDouble(rs, "numeric_value"), rs.getString("unit"));
        }, imei, Timestamp.from(from), Timestamp.from(to));

        Map<Long, TripInstrumentSnapshot> result = new LinkedHashMap<>();
        values.forEach((telemetryId, accumulator) -> result.put(telemetryId, accumulator.snapshot()));
        return result;
    }

    public Long latestTelemetryId(String imei, Instant from, Instant to) {
        return jdbc.queryForObject("""
                SELECT MAX(id) FROM telemetry
                WHERE imei = ? AND (server_time BETWEEN ? AND ? OR device_time BETWEEN ? AND ?)
                """, Long.class, imei, Timestamp.from(from), Timestamp.from(to), Timestamp.from(from), Timestamp.from(to));
    }

    public Map<Long, List<ParameterValue>> normalizedParameters(String imei, Instant from, Instant to,
                                                                 List<Long> telemetryIds) {
        if (telemetryIds.isEmpty()) return Map.of();
        String placeholders = String.join(",", telemetryIds.stream().map(id -> "?").toList());
        String sql = """
                SELECT n.telemetry_id, n.field_code, COALESCE(NULLIF(n.field_name, ''), n.field_code) AS label,
                       COALESCE(n.text_value, n.numeric_value::text, n.raw_value,
                           CASE WHEN n.boolean_value IS NULL THEN NULL ELSE n.boolean_value::text END, '-') AS display_value,
                       n.unit, COALESCE(NULLIF(n.category, ''), 'OTHER') AS category
                FROM telemetry_normalized n
                WHERE n.imei = ? AND n.telemetry_id IN (%s)
                ORDER BY n.telemetry_id, n.id
                """.formatted(placeholders);
        List<Object> args = new ArrayList<>();
        args.add(imei); args.addAll(telemetryIds);
        Map<Long, List<ParameterValue>> result = new LinkedHashMap<>();
        jdbc.query(Objects.requireNonNull(sql), (RowCallbackHandler) rs -> result.computeIfAbsent(rs.getLong("telemetry_id"), ignored -> new ArrayList<>()).add(
                new ParameterValue(rs.getString("field_code"), rs.getString("label"),
                        rs.getString("display_value"), rs.getString("unit"), rs.getString("category"))
        ), args.toArray());
        String ioSql = """
                SELECT i.telemetry_id, 'io.' || i.io_id AS field_code,
                       COALESCE(NULLIF(i.io_name, ''), 'IO ' || i.io_id) AS label,
                       COALESCE(i.real_value::text, i.numeric_value::text, i.raw_value, '-') AS display_value,
                       i.unit, COALESCE(NULLIF(i.io_category, ''), 'OTHER') AS category
                FROM telemetry_io i
                WHERE i.imei = ? AND i.telemetry_id IN (%s)
                  AND NOT EXISTS (
                      SELECT 1 FROM telemetry_normalized n
                      WHERE n.telemetry_id = i.telemetry_id AND n.imei = i.imei
                        AND n.source_io_id = i.io_id
                  )
                ORDER BY i.telemetry_id, i.id
                """.formatted(placeholders);
        jdbc.query(Objects.requireNonNull(ioSql), (RowCallbackHandler) rs -> result.computeIfAbsent(rs.getLong("telemetry_id"), ignored -> new ArrayList<>()).add(
                new ParameterValue(rs.getString("field_code"), rs.getString("label"),
                        rs.getString("display_value"), rs.getString("unit"), rs.getString("category"))
        ), args.toArray());
        return result;
    }

    public List<TripEvent> events(String imei, Long companyId, Instant from, Instant to) {
        return jdbc.query("""
                SELECT e.id, e.telemetry_id,
                       CASE WHEN e.event_io_id = '239' THEN 'Ignition ' || CASE WHEN COALESCE(e.real_value::text, e.numeric_value::text, e.raw_value, t.io_data ->> e.event_io_id, t.io ->> e.event_io_id) IN ('1','true','TRUE') THEN 'ON' ELSE 'OFF' END ELSE COALESCE(NULLIF(mapping.source_name, ''), NULLIF(e.io_name, ''), NULLIF(e.title, ''), e.event_code, 'Telemetry event') END AS title,
                       CASE WHEN NULLIF(e.message, '') IS NOT NULL AND e.message LIKE '%=%' THEN e.message ELSE COALESCE(NULLIF(e.message, ''), COALESCE(NULLIF(e.title, ''), e.event_code, 'Telemetry event')) || ' = ' || COALESCE(e.real_value::text, e.numeric_value::text, e.raw_value, e.metadata->>'rawValue', t.io_data ->> e.event_io_id, t.io ->> e.event_io_id, '-') END AS message, COALESCE(e.severity, 'INFO') AS severity,
                       e.occurred_at, COALESCE(trigger.latitude, e.latitude) AS latitude,
                       COALESCE(trigger.longitude, e.longitude) AS longitude,
                       COALESCE(trigger.speed, e.speed) AS speed,
                       CASE WHEN trigger.latitude IS NOT NULL AND trigger.longitude IS NOT NULL
                            THEN 'TRIGGER_TELEMETRY_GPS' ELSE 'EVENT_RECORDED_GPS' END AS location_source
                FROM telemetry_events e
                LEFT JOIN telemetry t ON t.id = e.telemetry_id
                LEFT JOIN telemetry trigger ON trigger.id = e.telemetry_id AND trigger.imei = e.imei
                LEFT JOIN LATERAL (
                    SELECT m.source_name
                    FROM device_io_mappings m
                    WHERE e.event_io_id IS NOT NULL AND m.source_io_id = e.event_io_id AND m.status = 'ACTIVE'
                      AND (m.dictionary_code = e.metadata ->> 'dictionaryCode' OR m.dictionary_code IS NULL OR e.metadata ->> 'dictionaryCode' IS NULL)
                      AND (m.source_protocol = e.metadata ->> 'sourceProtocol' OR m.source_protocol IN ('TELTONIKA_AUTO', 'ANY')
                           OR m.source_protocol IS NULL OR e.metadata ->> 'sourceProtocol' IS NULL)
                    ORDER BY CASE WHEN m.dictionary_code = e.metadata ->> 'dictionaryCode' THEN 0 ELSE 1 END,
                             CASE WHEN m.source_protocol = e.metadata ->> 'sourceProtocol' THEN 0 WHEN m.source_protocol = 'TELTONIKA_AUTO' THEN 1 ELSE 2 END,
                             CASE WHEN m.normalized_field_id IS NOT NULL THEN 0 ELSE 1 END, m.id DESC
                    LIMIT 1
                ) mapping ON TRUE
                WHERE e.imei = ? AND (e.company_id IS NULL OR e.company_id = ?)
                  AND e.occurred_at BETWEEN ? AND ?
                ORDER BY e.occurred_at, e.id
                """, (rs, rowNum) -> tripEvent(rs), imei, companyId, Timestamp.from(from), Timestamp.from(to));
    }

    public List<TripEvent> selectedEvents(String imei, Long companyId, List<TimeWindow> ranges) {
        if (ranges == null || ranges.isEmpty()) return List.of();
        String values = String.join(",", ranges.stream().map(ignored -> "(?::timestamptz, ?::timestamptz)").toList());
        String sql = """
                WITH selected_ranges(from_at, to_at) AS (VALUES %s)
                SELECT e.id, e.telemetry_id,
                       CASE WHEN e.event_io_id = '239' THEN 'Ignition ' || CASE WHEN COALESCE(e.real_value::text, e.numeric_value::text, e.raw_value, t.io_data ->> e.event_io_id, t.io ->> e.event_io_id) IN ('1','true','TRUE') THEN 'ON' ELSE 'OFF' END ELSE COALESCE(NULLIF(mapping.source_name, ''), NULLIF(e.io_name, ''), NULLIF(e.title, ''), e.event_code, 'Telemetry event') END AS title,
                       CASE WHEN NULLIF(e.message, '') IS NOT NULL AND e.message LIKE '%=%' THEN e.message ELSE COALESCE(NULLIF(e.message, ''), COALESCE(NULLIF(e.title, ''), e.event_code, 'Telemetry event')) || ' = ' || COALESCE(e.real_value::text, e.numeric_value::text, e.raw_value, e.metadata->>'rawValue', t.io_data ->> e.event_io_id, t.io ->> e.event_io_id, '-') END AS message, COALESCE(e.severity, 'INFO') AS severity,
                       e.occurred_at, COALESCE(trigger.latitude, e.latitude) AS latitude,
                       COALESCE(trigger.longitude, e.longitude) AS longitude,
                       COALESCE(trigger.speed, e.speed) AS speed,
                       CASE WHEN trigger.latitude IS NOT NULL AND trigger.longitude IS NOT NULL
                            THEN 'TRIGGER_TELEMETRY_GPS' ELSE 'EVENT_RECORDED_GPS' END AS location_source
                FROM telemetry_events e
                LEFT JOIN telemetry trigger ON trigger.id = e.telemetry_id AND trigger.imei = e.imei
                LEFT JOIN LATERAL (
                    SELECT m.source_name
                    FROM device_io_mappings m
                    WHERE e.event_io_id IS NOT NULL AND m.source_io_id = e.event_io_id AND m.status = 'ACTIVE'
                      AND (m.dictionary_code = e.metadata ->> 'dictionaryCode' OR m.dictionary_code IS NULL OR e.metadata ->> 'dictionaryCode' IS NULL)
                      AND (m.source_protocol = e.metadata ->> 'sourceProtocol' OR m.source_protocol IN ('TELTONIKA_AUTO', 'ANY')
                           OR m.source_protocol IS NULL OR e.metadata ->> 'sourceProtocol' IS NULL)
                    ORDER BY CASE WHEN m.dictionary_code = e.metadata ->> 'dictionaryCode' THEN 0 ELSE 1 END,
                             CASE WHEN m.source_protocol = e.metadata ->> 'sourceProtocol' THEN 0 WHEN m.source_protocol = 'TELTONIKA_AUTO' THEN 1 ELSE 2 END,
                             CASE WHEN m.normalized_field_id IS NOT NULL THEN 0 ELSE 1 END, m.id DESC
                    LIMIT 1
                ) mapping ON TRUE
                WHERE e.imei = ?
                  AND (e.company_id IS NULL OR e.company_id = ?)
                  AND EXISTS (
                      SELECT 1 FROM selected_ranges r
                      WHERE e.occurred_at BETWEEN r.from_at AND r.to_at
                  )
                ORDER BY e.occurred_at, e.id
                """.formatted(values);
        List<Object> args = selectedRangeArgs(ranges);
        args.add(imei);
        args.add(companyId);
        return jdbc.query(Objects.requireNonNull(sql), (rs, rowNum) -> tripEvent(rs), args.toArray());
    }

    public List<TripLogRow> logs(String imei, Instant from, Instant to, List<TelemetryPoint> points) {
        Map<Long, List<ParameterValue>> parameters = normalizedParameters(
                imei, from, to, points.stream().map(telemetryPoint -> telemetryPoint.id()).toList());
        Map<Long,JsonNode> decodedBle = decodedBleHistory(imei,points.stream().map(TelemetryPoint::id).toList());
        Map<Long,java.util.Set<String>> bleCodes = bleParameterCodes(imei,points.stream().map(TelemetryPoint::id).toList());
        List<VehicleAssignmentPeriod> vehicleAssignments = vehicleAssignmentPeriods(imei, from, to);
        List<DriverAssignmentPeriod> driverAssignments = driverAssignmentPeriods(imei, from, to);
        return points.stream().map(point -> {
            String historicalDriver = valueOrDash(point.driverName());
            if ("-".equals(historicalDriver)) historicalDriver = driverAt(driverAssignments, point.occurredAt());
            String plateNumber = vehiclePlateAt(vehicleAssignments, point.occurredAt());
            return new TripLogRow(
                    point.id(), imei, point.occurredAt().toString(), point.receivedAt().toString(), point.protocol(), point.channel(),
                    historicalDriver, plateNumber, canonicalVehicleStatus(point.vehicleStatus()),
                    point.latitude(), point.longitude(), point.altitude(), point.angle(), point.speed(),
                    point.satellites(), point.hdop(), decodedLogParameters(parameters.getOrDefault(point.id(),List.of()),
                        bleCodes.getOrDefault(point.id(),java.util.Set.of()),decodedBle.get(point.id())),
                    decodedBle.getOrDefault(point.id(),JsonNodeFactory.instance.arrayNode()));
        }).toList();
    }

    /** Read only the selected receiver's source packets; beacon identity alone never selects history. */
    public Map<Long,JsonNode> decodedBleHistory(String imei,List<Long> ids) {
        if(ids.isEmpty() || !Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='ble_observations' AND column_name='decoded_payload')",Boolean.class)))return Map.of();
        String placeholders=String.join(",",ids.stream().map(id->"?").toList());
        List<Object> args=new ArrayList<>();args.add(imei);args.addAll(ids);
        Map<Long,JsonNode> result=new LinkedHashMap<>();
        jdbc.query("""
            SELECT o.source_telemetry_id,o.io_id,o.block_index,o.raw_identifier,o.parser_status,
                   o.parser_error::text,o.decoded_payload::text,d.id receiver_id,t.imei
            FROM telemetry t JOIN devices d ON d.imei=t.imei AND d.deleted_at IS NULL
            JOIN ble_observations o ON o.source_telemetry_id=t.id
                AND o.source_telemetry_server_time=t.server_time AND o.company_id=d.company_id
                AND o.gateway_device_id=d.id AND o.gateway_imei=t.imei
            WHERE t.imei=? AND t.id IN (%s) AND o.io_id IN(548,10500)
            ORDER BY t.id,o.io_id,o.block_index
            """.formatted(placeholders),(RowCallbackHandler)rs->{
                com.fasterxml.jackson.databind.node.ObjectNode item=JsonNodeFactory.instance.objectNode();
                String raw=rs.getString("decoded_payload");
                if(raw!=null) {
                    try {
                        JsonNode parsed=JSON.readTree(raw);
                        if(parsed.isObject() && rs.getString("imei").equals(parsed.path("source").path("receiverImei").asText())
                                && parsed.path("source").path("receiverDeviceId").asLong()==rs.getLong("receiver_id"))item=(com.fasterxml.jackson.databind.node.ObjectNode)parsed;
                        else item.put("historyError","SOURCE_RECEIVER_MISMATCH");
                    } catch(com.fasterxml.jackson.core.JsonProcessingException invalid) {item.put("historyError","INVALID_STORED_BLE_JSON");}
                }
                item.put("storedIoId",rs.getInt("io_id"));item.put("storedBlockIndex",rs.getInt("block_index"));
                item.put("storedIdentifier",rs.getString("raw_identifier"));item.put("parserStatus",rs.getString("parser_status"));
                String error=rs.getString("parser_error");
                if(error!=null)try{item.put("historyError",JSON.readTree(error).path("code").asText("BLE_PARSE_ERROR"));}
                catch(com.fasterxml.jackson.core.JsonProcessingException invalid){item.put("historyError","BLE_PARSE_ERROR");}
                var array=(com.fasterxml.jackson.databind.node.ArrayNode)result.computeIfAbsent(rs.getLong("source_telemetry_id"),ignored->JsonNodeFactory.instance.arrayNode());
                array.add(item);
            },args.toArray());
        return result;
    }

    private Map<Long,java.util.Set<String>> bleParameterCodes(String imei,List<Long> ids) {
        if(ids.isEmpty())return Map.of();
        String placeholders=String.join(",",ids.stream().map(id->"?").toList());
        List<Object> args=new ArrayList<>();args.add(imei);args.addAll(ids);
        Map<Long,java.util.Set<String>> result=new LinkedHashMap<>();
        jdbc.query("SELECT telemetry_id,field_code,source_io_id FROM telemetry_normalized WHERE imei=? AND telemetry_id IN ("+placeholders+") AND source_io_id IN('548','10500')",
            (RowCallbackHandler)rs->result.computeIfAbsent(rs.getLong("telemetry_id"),ignored->new java.util.LinkedHashSet<>()).add(rs.getString("field_code")),args.toArray());
        // Include raw telemetry_io names even if there is no normalized dictionary mapping.
        jdbc.query("SELECT telemetry_id,io_id FROM telemetry_io WHERE imei=? AND telemetry_id IN ("+placeholders+") AND io_id IN('548','10500')",
            (RowCallbackHandler)rs->result.computeIfAbsent(rs.getLong("telemetry_id"),ignored->new java.util.LinkedHashSet<>()).add("io."+rs.getString("io_id")),args.toArray());
        return result;
    }

    private List<ParameterValue> decodedLogParameters(List<ParameterValue> original,java.util.Set<String> rawCodes,JsonNode blocks) {
        List<ParameterValue> values=new ArrayList<>(original.stream().filter(p->!rawCodes.contains(p.fieldCode())).toList());
        Map<String,ParameterValue> parsed=new LinkedHashMap<>();
        if(blocks!=null)for(JsonNode block:blocks) {
            int io=block.path("storedIoId").asInt();String id=block.path("storedIdentifier").asText("Unresolved");
            String key="ble.parsed."+io+"."+id;
            List<String> fields=new ArrayList<>();
            fields.add(block.path("sensor").path("type").asText("BLE"));
            JsonNode m=block.path("measurement"),sensor=m.path("sensorData");
            String instance=block.path("identity").path("instanceId").asText(null);
            if(instance==null)instance=m.path("advertisementData").path("instanceId").asText(null);
            if(instance==null && "CUSTOM".equals(block.path("identity").path("protocol").asText()))instance=block.path("identity").path("value").asText(null);
            String mac=com.alels.backend.telemetry.ble.service.BleMacAddress.displayMac(
                block.path("sensor").path("type").asText(),instance,block.path("sensor").path("verifiedMac").asText(null));
            if(mac!=null)fields.add("MAC "+mac);
            appendBleValue(fields,m,"rssiDbm","RSSI "," dBm");
            JsonNode distance=m.path("distance").path("meters");
            if(distance.isNumber())fields.add("Estimated Distance ~"+String.format(java.util.Locale.ROOT,
                distance.asDouble()<0.01?"%.2g":distance.asDouble()>=1000?"%.4g":"%.2f",distance.asDouble())+" m");
            appendBleValue(fields,m,"batteryMillivolts","Battery "," mV");
            appendBleValue(fields,m,"temperatureCelsius","Temperature "," °C");
            appendBleValue(fields,sensor,"humidityPercent","Humidity "," %RH");
            if(sensor.path("movement").isBoolean())fields.add(sensor.path("movement").asBoolean()?"Moving":"Not Moving");
            appendBleValue(fields,sensor,"movementCounter","Movement Counter ","");
            appendBleValue(fields,sensor,"pitchDegrees","Pitch ","°");appendBleValue(fields,sensor,"rollDegrees","Roll ","°");
            appendBleValue(fields,sensor,"magnet","Magnet ","");appendBleValue(fields,sensor,"magnetCounter","Magnet Counter ","");
            String parserStatus=block.path("parserStatus").asText();if(!"VALID".equals(parserStatus))fields.add(parserStatus);
            appendBleValue(fields,block,"historyError","Diagnostic ","");
            if(m.hasNonNull("sensorCapture") && !"DECODED".equals(m.path("sensorCapture").path("status").asText()))
                fields.add(m.path("sensorCapture").path("status").asText()+": "+m.path("sensorCapture").path("reason").asText());
            var errors=sensor.path("fieldErrors").fields();while(errors.hasNext()){var error=errors.next();fields.add(error.getKey()+": "+error.getValue().asText());}
            String text=String.join("; ",fields);
            if(parsed.containsKey(key))text=parsed.get(key).value()+" | "+text;
            parsed.put(key,new ParameterValue(key,"BLE "+id+" (IO "+io+")",text,"","BLE"));
        }
        values.addAll(parsed.values());
        if(parsed.isEmpty() && !rawCodes.isEmpty())values.add(new ParameterValue("ble.parsed.pending","BLE parsed data","Parsing pending: stored decoded BLE data is not yet available.","","BLE"));
        return values;
    }
    private void appendBleValue(List<String> fields,JsonNode values,String key,String prefix,String unit) {
        if(values.hasNonNull(key))fields.add(prefix+values.path(key).asText()+unit);
    }

    public List<VehicleAssignmentPeriod> vehicleAssignmentPeriods(String imei, Instant from, Instant to) {
        return jdbc.query("""
                SELECT a.assigned_at AS start_at,
                       CASE WHEN a.removed_at IS NOT NULL THEN a.removed_at
                            WHEN a.assignment_status = 'ACTIVE' THEN NULL
                            ELSE a.updated_at END AS end_at,
                       v.plate_number
                FROM devices d
                JOIN vehicle_device_assignments a ON a.device_id = d.id AND a.deleted_at IS NULL
                JOIN vehicles v ON v.id = a.vehicle_id
                WHERE d.imei = ?
                  AND a.assigned_at <= ?
                  AND COALESCE(a.removed_at, CASE WHEN a.assignment_status = 'ACTIVE' THEN NULL ELSE a.updated_at END, 'infinity'::timestamptz) >= ?
                ORDER BY a.assigned_at DESC, a.id DESC
                """, (rs, rowNum) -> new VehicleAssignmentPeriod(
                rs.getTimestamp("start_at").toInstant(), timestampInstant(rs, "end_at"), valueOrDash(rs.getString("plate_number"))),
                imei, Timestamp.from(to), Timestamp.from(from));
    }

    public List<DriverAssignmentPeriod> driverAssignmentPeriods(String imei, Instant from, Instant to) {
        return jdbc.query("""
                WITH device_scope AS (
                    SELECT id, company_id FROM devices WHERE imei = ? LIMIT 1
                ), manual_direct AS (
                    SELECT a.assigned_at AS start_at,
                           CASE WHEN a.removed_at IS NOT NULL THEN a.removed_at
                                WHEN a.assignment_status = 'ACTIVE' THEN NULL
                                ELSE a.updated_at END AS end_at,
                           COALESCE(NULLIF(driver.driver_name, ''), NULLIF(driver.full_name, ''), NULLIF(driver.driver_code, '')) AS driver_name
                    FROM device_scope d
                    JOIN driver_manual_assignments a ON a.device_id = d.id AND a.company_id = d.company_id AND a.deleted_at IS NULL
                    JOIN asset_drivers driver ON driver.id = a.driver_id
                    WHERE a.assigned_at <= ?
                      AND COALESCE(a.removed_at, CASE WHEN a.assignment_status = 'ACTIVE' THEN NULL ELSE a.updated_at END, 'infinity'::timestamptz) >= ?
                ), manual_vehicle AS (
                    SELECT GREATEST(a.assigned_at, vehicle_assignment.assigned_at) AS start_at,
                           CASE
                               WHEN a.removed_at IS NULL AND a.assignment_status = 'ACTIVE'
                                AND vehicle_assignment.removed_at IS NULL AND vehicle_assignment.assignment_status = 'ACTIVE' THEN NULL
                               ELSE LEAST(
                                   COALESCE(a.removed_at, CASE WHEN a.assignment_status = 'ACTIVE' THEN NULL ELSE a.updated_at END, 'infinity'::timestamptz),
                                   COALESCE(vehicle_assignment.removed_at, CASE WHEN vehicle_assignment.assignment_status = 'ACTIVE' THEN NULL ELSE vehicle_assignment.updated_at END, 'infinity'::timestamptz)
                               )
                           END AS end_at,
                           COALESCE(NULLIF(driver.driver_name, ''), NULLIF(driver.full_name, ''), NULLIF(driver.driver_code, '')) AS driver_name
                    FROM device_scope d
                    JOIN vehicle_device_assignments vehicle_assignment
                      ON vehicle_assignment.device_id = d.id AND vehicle_assignment.company_id = d.company_id AND vehicle_assignment.deleted_at IS NULL
                    JOIN driver_manual_assignments a
                      ON a.vehicle_id = vehicle_assignment.vehicle_id AND a.company_id = d.company_id AND a.deleted_at IS NULL
                    JOIN asset_drivers driver ON driver.id = a.driver_id
                    WHERE GREATEST(a.assigned_at, vehicle_assignment.assigned_at) <= ?
                      AND LEAST(
                          COALESCE(a.removed_at, CASE WHEN a.assignment_status = 'ACTIVE' THEN NULL ELSE a.updated_at END, 'infinity'::timestamptz),
                          COALESCE(vehicle_assignment.removed_at, CASE WHEN vehicle_assignment.assignment_status = 'ACTIVE' THEN NULL ELSE vehicle_assignment.updated_at END, 'infinity'::timestamptz)
                      ) >= ?
                ), automatic AS (
                    SELECT session.started_at AS start_at,
                           CASE WHEN session.ended_at IS NOT NULL THEN session.ended_at
                                WHEN session.session_status = 'ACTIVE' THEN NULL
                                ELSE session.last_seen_at END AS end_at,
                           COALESCE(NULLIF(driver.driver_name, ''), NULLIF(driver.full_name, ''), NULLIF(driver.driver_code, '')) AS driver_name
                    FROM device_scope d
                    JOIN driver_auto_sessions session ON session.device_id = d.id AND session.company_id = d.company_id
                    JOIN asset_drivers driver ON driver.id = session.driver_id
                    WHERE session.started_at <= ?
                      AND COALESCE(session.ended_at, CASE WHEN session.session_status = 'ACTIVE' THEN NULL ELSE session.last_seen_at END, 'infinity'::timestamptz) >= ?
                )
                SELECT start_at, end_at, driver_name
                FROM (
                    SELECT * FROM automatic
                    UNION ALL SELECT * FROM manual_direct
                    UNION ALL SELECT * FROM manual_vehicle
                ) assignments
                WHERE driver_name IS NOT NULL
                ORDER BY start_at DESC
                """, (rs, rowNum) -> new DriverAssignmentPeriod(
                rs.getTimestamp("start_at").toInstant(), timestampInstant(rs, "end_at"), valueOrDash(rs.getString("driver_name"))),
                imei, Timestamp.from(to), Timestamp.from(from), Timestamp.from(to), Timestamp.from(from),
                Timestamp.from(to), Timestamp.from(from));
    }

    public static String vehiclePlateAt(List<VehicleAssignmentPeriod> periods, Instant occurredAt) {
        return periods.stream().filter(period -> period.includes(occurredAt)).map(vehicleAssignmentPeriod -> vehicleAssignmentPeriod.plateNumber())
                .filter(value -> value != null && !value.isBlank() && !"-".equals(value)).findFirst().orElse("-");
    }

    public static String driverAt(List<DriverAssignmentPeriod> periods, Instant occurredAt) {
        return periods.stream().filter(period -> period.includes(occurredAt)).map(driverAssignmentPeriod -> driverAssignmentPeriod.driverName())
                .filter(value -> value != null && !value.isBlank() && !"-".equals(value)).findFirst().orElse("-");
    }

    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        Object value = rs.getObject(column);
        if (value == null) return null;
        if (value instanceof Number number) return number.doubleValue();
        try {
            return Double.valueOf(value.toString());
        } catch (NumberFormatException exception) {
            throw new SQLException("Column " + column + " is not numeric: " + value, exception);
        }
    }

    private static Instant timestampInstant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static String canonicalVehicleStatus(String value) {
        if (value == null) return "UNKNOWN";
        String status = value.trim().toUpperCase(java.util.Locale.ROOT);
        return List.of("STOP", "IDLE", "TRIP").contains(status) ? status : "UNKNOWN";
    }

    private static String valueOrDash(String value) {
        return value == null || value.isBlank() ? "-" : value.trim();
    }

    private TripEvent tripEvent(ResultSet rs) throws SQLException {
        return new TripEvent(
                rs.getLong("id"), rs.getObject("telemetry_id", Long.class), rs.getString("title"),
                rs.getString("message"), rs.getString("severity"), rs.getString("occurred_at"),
                nullableDouble(rs, "latitude"), nullableDouble(rs, "longitude"),
                nullableDouble(rs, "speed"), rs.getString("location_source"));
    }

    private static Double nullableDoubleOptional(ResultSet rs,String column) throws SQLException {try{return nullableDouble(rs,column);}catch(SQLException ignored){return null;}}

    private TelemetryPoint point(ResultSet rs) throws SQLException {
        return new TelemetryPoint(rs.getLong("id"), rs.getTimestamp("occurred_at").toInstant(),
                rs.getTimestamp("received_at").toInstant(),
                nullableDouble(rs, "latitude"), nullableDouble(rs, "longitude"),
                nullableDouble(rs, "speed"), rs.getObject("angle", Integer.class),
                rs.getObject("altitude", Integer.class), rs.getObject("satellites", Integer.class),
                nullableDouble(rs, "hdop"), rs.getString("protocol"), rs.getString("channel"),
                rs.getString("driver_name"), rs.getString("vehicle_status"),
                nullableDouble(rs, "ignition"), nullableDouble(rs, "movement"),
                nullableDouble(rs, "fuel_level"), nullableDouble(rs, "fuel_rate"),
                nullableDouble(rs, "fuel_used"), nullableDoubleOptional(rs, "odometer"));
    }


    private static final class InstrumentAccumulator {
        private Double engineRpm;
        private Double fuelLevel;
        private Double fuelConsumption;
        private String fuelConsumptionUnit;
        private Double batterySoc;
        private Double highVoltageBatteryVoltage;
        private Double highVoltageBatteryCurrent;
        private Double batteryPowerKw;
        private Double gasLevelPressure;
        private String gasLevelPressureUnit;
        private Double gasConsumption;
        private String gasConsumptionUnit;

        void acceptNormalized(String fieldCode, Double value, String unit) {
            if (fieldCode == null || value == null) return;
            switch (fieldCode) {
                case "engine_rpm" -> engineRpm = prefer(engineRpm, value);
                case "fuel_level" -> fuelLevel = prefer(fuelLevel, value);
                case "fuel_rate" -> { fuelConsumption = prefer(fuelConsumption, value); fuelConsumptionUnit = preferUnit(fuelConsumptionUnit, unit, "l/h"); }
                case "fuel_used" -> { if (fuelConsumption == null) { fuelConsumption = value; fuelConsumptionUnit = preferUnit(null, unit, "l"); } }
                case "battery_soc" -> batterySoc = prefer(batterySoc, value);
                case "high_voltage_battery_voltage" -> highVoltageBatteryVoltage = prefer(highVoltageBatteryVoltage, value);
                case "high_voltage_battery_current" -> highVoltageBatteryCurrent = prefer(highVoltageBatteryCurrent, value);
                default -> { }
            }
        }

        void acceptIo(String ioName, Double value, String unit) {
            if (ioName == null || value == null) return;
            String name = ioName.trim().toLowerCase();
            if ((name.equals("engine rpm") || name.equals("engine speed")) && engineRpm == null) engineRpm = value;
            else if ((name.equals("fuel level") || name.equals("fuel level percent")) && fuelLevel == null) fuelLevel = value;
            else if ((name.equals("fuel rate") || name.equals("fuel consumption")) && fuelConsumption == null) {
                fuelConsumption = value; fuelConsumptionUnit = preferUnit(null, unit, name.equals("fuel rate") ? "l/h" : null);
            } else if ((name.equals("generic state of charge") || name.equals("battery level percent")) && batterySoc == null) batterySoc = value;
            else if ((name.equals("cng level") || name.equals("lpg level"))) {
                gasLevelPressure = prefer(gasLevelPressure, value); gasLevelPressureUnit = preferUnit(gasLevelPressureUnit, unit, "%");
            } else if (name.contains("gas") && name.contains("pressure")) {
                if (gasLevelPressure == null || "%".equals(gasLevelPressureUnit)) { gasLevelPressure = value; gasLevelPressureUnit = preferUnit(unit, null, "kPa"); }
            } else if (name.equals("cng used") || name.equals("lpg used")) {
                gasConsumption = prefer(gasConsumption, value); gasConsumptionUnit = preferUnit(gasConsumptionUnit, unit, name.startsWith("cng") ? "kg" : "l");
            } else if (name.contains("battery") && name.contains("power") && batteryPowerKw == null) {
                batteryPowerKw = toKilowatts(value, unit);
            }
        }

        TripInstrumentSnapshot snapshot() {
            Double computedPower = batteryPowerKw;
            if (computedPower == null && highVoltageBatteryVoltage != null && highVoltageBatteryCurrent != null) {
                computedPower = Math.abs(highVoltageBatteryVoltage * highVoltageBatteryCurrent) / 1000.0;
            }
            return new TripInstrumentSnapshot(engineRpm, fuelLevel, fuelConsumption, fuelConsumptionUnit,
                    batterySoc, computedPower, gasLevelPressure, gasLevelPressureUnit, gasConsumption, gasConsumptionUnit);
        }

        private static Double prefer(Double current, Double candidate) { return current == null ? candidate : current; }
        private static String preferUnit(String current, String candidate, String fallback) {
            if (current != null && !current.isBlank()) return current;
            if (candidate != null && !candidate.isBlank() && !"-".equals(candidate)) return candidate;
            return fallback;
        }
        private static Double toKilowatts(Double value, String unit) {
            if (value == null) return null;
            String normalized = unit == null ? "" : unit.trim().toLowerCase();
            return normalized.equals("w") || normalized.equals("watt") || normalized.equals("watts") ? Math.abs(value) / 1000.0 : Math.abs(value);
        }
    }



    public Optional<InstrumentSourceProfile> instrumentSourceProfile(Long companyId, Long profileId) {
        List<InstrumentSourceProfile> rows = jdbc.query("""
                SELECT id, profile_name, rpm_source, speed_source, level_source,
                       consumption_source, odometer_source, is_company_default
                FROM trip_route_instrument_source_profiles
                WHERE company_id = ? AND id = ?
                """, (rs, rowNum) -> new InstrumentSourceProfile(
                rs.getLong("id"), rs.getString("profile_name"), rs.getString("rpm_source"),
                rs.getString("speed_source"), rs.getString("level_source"),
                rs.getString("consumption_source"), rs.getString("odometer_source"),
                rs.getBoolean("is_company_default")), companyId, profileId);
        return rows.stream().findFirst();
    }

    public Long effectiveInstrumentSourceProfileId(Long companyId, Long deviceId) {
        List<Long> rows = jdbc.query("""
                SELECT COALESCE(a.profile_id, d.id) AS profile_id
                FROM (SELECT 1) seed
                LEFT JOIN trip_route_instrument_source_assignments a
                       ON a.company_id = ? AND a.device_id = ?
                LEFT JOIN trip_route_instrument_source_profiles d
                       ON d.company_id = ? AND d.is_company_default = TRUE
                WHERE a.profile_id IS NOT NULL OR d.id IS NOT NULL
                LIMIT 1
                """, (rs, rowNum) -> rs.getLong("profile_id"), companyId, deviceId, companyId);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public record VehicleAssignmentPeriod(Instant startAt, Instant endAt, String plateNumber) {
        boolean includes(Instant value) { return value != null && !value.isBefore(startAt) && (endAt == null || !value.isAfter(endAt)); }
    }
    public record DriverAssignmentPeriod(Instant startAt, Instant endAt, String driverName) {
        boolean includes(Instant value) { return value != null && !value.isBefore(startAt) && (endAt == null || !value.isAfter(endAt)); }
    }

    public record EnergyCostProfile(Double unitPrice, String currency) {}
    public record TimeWindow(Instant from, Instant to) {}
    public record RouteWindow(String tripId, Instant from, Instant to) {}
    public record TelemetryPoint(Long id, Instant occurredAt, Instant receivedAt, Double latitude, Double longitude, Double speed,
                                 Integer angle, Integer altitude, Integer satellites, Double hdop,
                                 String protocol, String channel, String driverName, String vehicleStatus,
                                 Double ignition, Double movement, Double fuelLevel, Double fuelRate, Double fuelUsed, Double odometer) {
        public TelemetryPoint(Long id, Instant occurredAt, Instant receivedAt, Double latitude, Double longitude, Double speed,
                              Integer angle, Integer altitude, Integer satellites, Double hdop,
                              String protocol, String channel, String driverName, String vehicleStatus,
                              Double ignition, Double movement) {
            this(id, occurredAt, receivedAt, latitude, longitude, speed, angle, altitude, satellites, hdop, protocol, channel,
                    driverName, vehicleStatus, ignition, movement, null, null, null, null);
        }
    }
}
