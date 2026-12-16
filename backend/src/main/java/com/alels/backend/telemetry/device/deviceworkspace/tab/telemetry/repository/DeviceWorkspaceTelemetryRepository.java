package com.alels.backend.telemetry.device.deviceworkspace.tab.telemetry.repository;

import java.util.Objects;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.sql.ResultSet;
import java.sql.SQLException;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.alels.backend.telemetry.device.deviceworkspace.tab.telemetry.dto.DeviceWorkspaceTelemetryDtos.DataParameter;
import com.alels.backend.telemetry.device.deviceworkspace.tab.telemetry.dto.DeviceWorkspaceTelemetryDtos.DeviceInfo;
import com.alels.backend.telemetry.device.deviceworkspace.tab.telemetry.dto.DeviceWorkspaceTelemetryDtos.DriverInfo;
import com.alels.backend.telemetry.device.deviceworkspace.tab.telemetry.dto.DeviceWorkspaceTelemetryDtos.RecentEvent;
import com.alels.backend.telemetry.device.deviceworkspace.tab.telemetry.dto.DeviceWorkspaceTelemetryDtos.TrackPoint;
import com.alels.backend.telemetry.device.deviceworkspace.tab.telemetry.dto.DeviceWorkspaceTelemetryDtos.VehicleInfo;
import com.alels.backend.telemetry.device.deviceworkspace.tab.telemetry.dto.DeviceWorkspaceTelemetryDtos.InstrumentMapping;
import com.alels.backend.telemetry.device.deviceworkspace.tab.telemetry.dto.DeviceWorkspaceTelemetryDtos.WorkspaceConfiguration;

@Repository
public class DeviceWorkspaceTelemetryRepository {
    private final JdbcTemplate jdbc;

    public DeviceWorkspaceTelemetryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ScopedDevice> device(Long deviceId, String imei, Long companyId) {
        return jdbc.query("""
                SELECT d.id, d.company_id, d.imei,
                       COALESCE(db.brand_name, '-') AS brand,
                       COALESCE(dm.model_name, d.device_model, '-') AS model,
                       c.company_name,
                       (d.last_seen IS NOT NULL AND d.last_seen >= NOW() - interval '30 minutes') AS online,
                       COALESCE(d.tcp_enabled, TRUE) AS tcp_enabled,
                       d.last_seen
                FROM devices d
                JOIN companies c ON c.id = d.company_id AND c.deleted_at IS NULL
                LEFT JOIN device_brands db ON db.id = d.device_brand_id AND db.deleted_at IS NULL
                LEFT JOIN device_models dm ON dm.id = d.device_model_id AND dm.deleted_at IS NULL
                WHERE d.id = ? AND d.imei = ? AND d.company_id = ? AND d.deleted_at IS NULL
                LIMIT 1
                """, (rs, rowNum) -> new ScopedDevice(
                    new DeviceInfo(
                            rs.getLong("id"), rs.getString("imei"), rs.getString("brand"),
                            rs.getString("model"), rs.getString("company_name"), rs.getBoolean("online"),
                            rs.getBoolean("tcp_enabled"), rs.getString("last_seen")
                    ),
                    rs.getLong("company_id")
                ), deviceId, imei, companyId).stream().findFirst();
    }

    public Optional<VehicleResult> vehicle(Long deviceId, Long companyId) {
        return jdbc.query("""
                SELECT v.id,
                       COALESCE(NULLIF(v.vehicle_name, ''), NULLIF(v.vehicle_code, ''), NULLIF(v.vehicle_number, ''), '-') AS vehicle_name,
                       COALESCE(NULLIF(v.vehicle_code, ''), NULLIF(v.vehicle_number, ''), '-') AS vehicle_code,
                       COALESCE(v.plate_number, '-') AS plate_number,
                       COALESCE(vt.type_name, '-') AS vehicle_type,
                       COALESCE(vb.brand_name, '-') AS brand,
                       COALESCE(vm.model_name, '-') AS model,
                       v.year_manufacture,
                       COALESCE(et.energy_name, v.energy_code, '-') AS energy,
                       COALESCE(vot.ownership_name, '-') AS ownership,
                       CASE WHEN v.capacity_value IS NULL THEN '-'
                            ELSE v.capacity_value::text ||
                                 CASE WHEN vcu.unit_name IS NULL THEN '' ELSE ' ' || vcu.unit_name END END AS capacity,
                       COALESCE(country.country_name, v.country_code, '-') AS country,
                       COALESCE(v.operational_status, 'UNKNOWN') AS operational_status
                FROM vehicle_device_assignments assignment
                JOIN vehicles v ON v.id = assignment.vehicle_id AND v.deleted_at IS NULL
                LEFT JOIN vehicle_types vt ON vt.id = v.vehicle_type_id AND vt.deleted_at IS NULL
                LEFT JOIN vehicle_brands vb ON vb.id = v.brand_id AND vb.deleted_at IS NULL
                LEFT JOIN vehicle_models vm ON vm.id = v.model_id AND vm.deleted_at IS NULL
                LEFT JOIN energy_types et ON et.energy_code = v.energy_code
                LEFT JOIN vehicle_ownership_types vot ON vot.id = v.ownership_type_id AND vot.deleted_at IS NULL
                LEFT JOIN vehicle_capacity_units vcu ON vcu.id = v.capacity_unit_id AND vcu.deleted_at IS NULL
                LEFT JOIN energy_reference_countries country ON country.country_code = v.country_code
                WHERE assignment.device_id = ?
                  AND assignment.company_id = ?
                  AND assignment.assignment_status = 'ACTIVE'
                  AND assignment.deleted_at IS NULL
                ORDER BY assignment.assigned_at DESC
                LIMIT 1
                """, (rs, rowNum) -> new VehicleResult(
                    rs.getLong("id"),
                    new VehicleInfo(
                            true, rs.getString("vehicle_name"), rs.getString("vehicle_code"),
                            rs.getString("plate_number"), rs.getString("vehicle_type"), rs.getString("brand"),
                            rs.getString("model"), rs.getObject("year_manufacture", Integer.class),
                            rs.getString("energy"), rs.getString("ownership"), rs.getString("capacity"),
                            rs.getString("country"), rs.getString("operational_status")
                    )
                ), deviceId, companyId).stream().findFirst();
    }

    public Optional<DriverInfo> driver(Long deviceId, Long companyId) {
        return jdbc.query("""
                SELECT COALESCE(driver.driver_name, driver.full_name, driver.driver_code, '-') AS driver_name,
                       driver.driver_code, driver.employee_id,
                       driver.license_number, license.name AS license_type,
                       COALESCE(country.country_name, driver.country_code, '-') AS country,
                       driver.phone_number, driver.rfid_ibutton,
                       CASE WHEN NULLIF(driver.metadata ->> 'photo_filename', '') IS NULL THEN NULL
                            ELSE '/api/asset-register/drivers/photo/' || (driver.metadata ->> 'photo_filename') END AS photo_url,
                       COALESCE(driver.status, 'ACTIVE') AS status
                FROM (
                    SELECT active.driver_id, active.event_time
                    FROM (
                        SELECT manual.driver_id, manual.assigned_at AS event_time
                        FROM driver_manual_assignments manual
                        WHERE manual.device_id = ? AND manual.company_id = ? AND manual.assignment_status = 'ACTIVE' AND manual.deleted_at IS NULL
                        UNION ALL
                        SELECT auto_session.driver_id, auto_session.last_seen_at
                        FROM driver_auto_sessions auto_session
                        JOIN asset_drivers auto_driver ON auto_driver.id=auto_session.driver_id
                            AND auto_driver.company_id=auto_session.company_id
                        WHERE auto_session.device_id = ? AND auto_session.company_id = ? AND auto_session.session_status = 'ACTIVE'
                    ) active
                    ORDER BY active.event_time DESC
                    LIMIT 1
                ) selected
                JOIN asset_drivers driver ON driver.id = selected.driver_id AND driver.deleted_at IS NULL
                LEFT JOIN license_master license ON license.id = driver.license_master_id AND license.deleted_at IS NULL
                LEFT JOIN energy_reference_countries country ON country.country_code = driver.country_code
                """, (rs, rowNum) -> new DriverInfo(
                    true,
                    valueOrDash(rs.getString("driver_name")), valueOrDash(rs.getString("driver_code")),
                    valueOrDash(rs.getString("employee_id")), valueOrDash(rs.getString("license_number")),
                    valueOrDash(rs.getString("license_type")), valueOrDash(rs.getString("country")),
                    valueOrDash(rs.getString("phone_number")), valueOrDash(rs.getString("rfid_ibutton")),
                    rs.getString("photo_url"), valueOrDash(rs.getString("status"))
                ), deviceId, companyId, deviceId, companyId).stream().findFirst();
    }

    public Optional<LatestPacket> latestPacket(String imei) {
        return jdbc.query("""
                SELECT id, packet_sequence, server_time, device_time, protocol, channel, dictionary_code,
                       latitude, longitude, speed, angle, altitude, satellites, hdop,
                       priority, event_io_id,
                       vehicle_status,
                       io_data::text AS io_data
                FROM telemetry
                WHERE imei = ?
                ORDER BY COALESCE(device_time, server_time) DESC, server_time DESC, id DESC
                LIMIT 1
                """, (rs, rowNum) -> new LatestPacket(
                    rs.getLong("id"), rs.getObject("packet_sequence", Long.class),
                    rs.getString("server_time"), rs.getString("device_time"),
                    rs.getString("protocol"), rs.getString("channel"), rs.getString("dictionary_code"),
                    rs.getObject("latitude", Double.class), rs.getObject("longitude", Double.class),
                    rs.getObject("speed", Double.class), rs.getObject("angle", Integer.class),
                    rs.getObject("altitude", Integer.class), rs.getObject("satellites", Integer.class),
                    rs.getObject("hdop", Double.class), rs.getObject("priority", Integer.class),
                    rs.getObject("event_io_id", Integer.class), rs.getString("vehicle_status"), rs.getString("io_data")
                ), imei).stream().findFirst();
    }

    public Optional<String> lastKnownVehicleStatus(String imei, String deviceTime, String serverTime) {
        return jdbc.query("""
                SELECT vehicle_status FROM telemetry
                WHERE imei = ? AND vehicle_status IN ('STOP', 'IDLE', 'TRIP')
                  AND COALESCE(device_time, server_time) <= COALESCE(?::timestamptz, ?::timestamptz)
                ORDER BY COALESCE(device_time, server_time) DESC, server_time DESC, id DESC
                LIMIT 1
                """, (rs, rowNum) -> rs.getString("vehicle_status"), imei, deviceTime, serverTime)
                .stream().findFirst();
    }

    public List<TrackPoint> recentTrack(String imei, int limit) {
        return jdbc.query("""
                SELECT id, latitude, longitude, angle, speed, occurred_at
                FROM (
                    SELECT id, latitude, longitude, angle, speed,
                           COALESCE(device_time, server_time) AS occurred_at
                    FROM telemetry
                    WHERE imei = ?
                      AND latitude BETWEEN -90 AND 90
                      AND longitude BETWEEN -180 AND 180
                      AND NOT (latitude = 0 AND longitude = 0)
                    ORDER BY COALESCE(device_time, server_time) DESC, server_time DESC, id DESC
                    LIMIT ?
                ) recent
                ORDER BY occurred_at, id
                """, (rs, rowNum) -> new TrackPoint(
                    rs.getObject("latitude", Double.class), rs.getObject("longitude", Double.class),
                    rs.getObject("angle", Integer.class), rs.getObject("speed", Double.class),
                    rs.getString("occurred_at")
                ), imei, limit);
    }

    public List<List<TrackPoint>> historicalRoutes(String imei, int maximumPoints, int gapMinutes) {
        Map<Long, List<TrackPoint>> routes = new java.util.LinkedHashMap<>();
        jdbc.query("""
                WITH valid AS (
                    SELECT id, latitude, longitude, angle, speed,
                           COALESCE(device_time, server_time) AS occurred_at
                    FROM telemetry
                    WHERE imei = ?
                      AND latitude BETWEEN -90 AND 90
                      AND longitude BETWEEN -180 AND 180
                      AND NOT (latitude = 0 AND longitude = 0)
                ), boundaries AS (
                    SELECT *,
                           CASE WHEN LAG(occurred_at) OVER (ORDER BY occurred_at, id) IS NULL
                                  OR occurred_at - LAG(occurred_at) OVER (ORDER BY occurred_at, id) > (? * INTERVAL '1 minute')
                                THEN 1 ELSE 0 END AS starts_route
                    FROM valid
                ), segmented AS (
                    SELECT *, SUM(starts_route) OVER (ORDER BY occurred_at, id) AS route_id
                    FROM boundaries
                ), ranked AS (
                    SELECT *,
                           ROW_NUMBER() OVER (PARTITION BY route_id ORDER BY occurred_at, id) AS route_row,
                           COUNT(*) OVER (PARTITION BY route_id) AS route_count,
                           COUNT(*) OVER () AS total_count
                    FROM segmented
                )
                SELECT route_id, latitude, longitude, angle, speed, occurred_at
                FROM ranked
                WHERE route_row = 1
                   OR route_row = route_count
                   OR MOD(route_row - 1, GREATEST(1, CEIL(total_count::numeric / ?::numeric)::bigint)) = 0
                ORDER BY route_id, occurred_at
                """, rs -> {
            long routeId = rs.getLong("route_id");
            routes.computeIfAbsent(routeId, ignored -> new java.util.ArrayList<>()).add(new TrackPoint(
                    rs.getObject("latitude", Double.class), rs.getObject("longitude", Double.class),
                    rs.getObject("angle", Integer.class), rs.getObject("speed", Double.class),
                    rs.getString("occurred_at")
            ));
        }, imei, gapMinutes, maximumPoints);
        return routes.values().stream().filter(route -> route.size() > 1).toList();
    }

    public List<DataParameter> normalizedParameters(Long telemetryId, String imei) {
        return jdbc.query("""
                SELECT normalized.field_code, COALESCE(NULLIF(normalized.field_name, ''), normalized.field_code) AS label,
                       COALESCE(normalized.text_value, normalized.numeric_value::text,
                                CASE WHEN normalized.boolean_value IS NULL THEN NULL ELSE normalized.boolean_value::text END,
                                normalized.raw_value, '-') AS display_value,
                       normalized.numeric_value, normalized.boolean_value, normalized.unit, normalized.source_io_id,
                       COALESCE(NULLIF(mapping.category, ''), NULLIF(normalized.category, ''), 'OTHER') AS category,
                       normalized.source_protocol, normalized.dictionary_code, normalized.device_model_id
                FROM telemetry_normalized normalized
                LEFT JOIN device_io_mappings mapping ON mapping.id = normalized.mapping_id
                WHERE normalized.telemetry_id = ? AND normalized.imei = ?
                ORDER BY normalized.id
                """, (rs, rowNum) -> normalizedParameter(rs), telemetryId, imei);
    }

    private static DataParameter normalizedParameter(ResultSet rs) throws SQLException {
        return new DataParameter(
                    rs.getString("field_code"), rs.getString("label"), rs.getString("display_value"),
                    rs.getObject("numeric_value", Double.class), rs.getObject("boolean_value", Boolean.class),
                    rs.getString("unit"), rs.getString("source_io_id"), rs.getString("category"),
                    rs.getString("source_protocol"), rs.getString("dictionary_code"),
                    rs.getObject("device_model_id", Long.class)
                );
    }

    private record InstrumentSource(String field, String io) {}

    /** Last valid values for the selected sources, scoped to this receiver and the latest packet's time. */
    public List<DataParameter> latestInstrumentParameters(String imei, String deviceTime, String serverTime,
                                                         WorkspaceConfiguration configuration) {
        var sources = new LinkedHashSet<InstrumentSource>();
        for (InstrumentMapping mapping : configuration.instruments()) {
            addInstrumentSource(sources, mapping.primaryFieldCode(), mapping.primaryParameterId());
            addInstrumentSource(sources, mapping.fallbackFieldCode(), mapping.fallbackParameterId());
        }
        for (InstrumentMapping mapping : configuration.bottomItems()) {
            addInstrumentSource(sources, mapping.primaryFieldCode(), mapping.primaryParameterId());
        }
        if (sources.isEmpty()) return List.of();
        var arguments = new ArrayList<Object>();
        String values = sources.stream().map(source -> {
            arguments.add(source.field());
            arguments.add(source.io());
            return "(?::text, ?::text)";
        }).collect(java.util.stream.Collectors.joining(","));
        arguments.add(imei);
        arguments.add(deviceTime);
        arguments.add(serverTime);
        arguments.add(serverTime);
        return jdbc.query("""
                WITH sources(field_code, io_id) AS (VALUES %s)
                SELECT DISTINCT ON (n.field_code, COALESCE(n.source_io_id, ''))
                       n.field_code, COALESCE(NULLIF(n.field_name, ''), n.field_code) AS label,
                       COALESCE(n.text_value, n.numeric_value::text, n.boolean_value::text, n.raw_value) AS display_value,
                       n.numeric_value, n.boolean_value, n.unit, n.source_io_id,
                       COALESCE(NULLIF(mapping.category, ''), NULLIF(n.category, ''), 'OTHER') AS category,
                       n.source_protocol, n.dictionary_code, n.device_model_id
                FROM telemetry_normalized n
                JOIN sources s ON s.field_code = n.field_code AND s.io_id = COALESCE(n.source_io_id, '')
                JOIN telemetry t ON t.id = n.telemetry_id AND t.imei = n.imei
                LEFT JOIN device_io_mappings mapping ON mapping.id = n.mapping_id
                WHERE n.imei = ?
                  AND COALESCE(t.device_time, t.server_time) <= COALESCE(?::timestamptz, ?::timestamptz)
                  AND t.server_time <= ?::timestamptz
                  AND ((n.numeric_value IS NOT NULL AND n.numeric_value::text NOT IN ('NaN', 'Infinity', '-Infinity'))
                       OR n.boolean_value IS NOT NULL
                       OR (n.numeric_value IS NULL AND n.boolean_value IS NULL
                           AND LOWER(TRIM(COALESCE(n.text_value, n.raw_value, ''))) NOT IN
                          ('', '-', '–', '—', 'n/a', 'null', 'undefined', 'waiting for data', 'nan', 'infinity', '-infinity')))
                ORDER BY n.field_code, COALESCE(n.source_io_id, ''),
                         COALESCE(t.device_time, t.server_time) DESC, t.server_time DESC, t.id DESC, n.id DESC
                """.formatted(values), (rs, rowNum) -> normalizedParameter(rs), arguments.toArray());
    }

    private static void addInstrumentSource(java.util.Set<InstrumentSource> sources, String field, String io) {
        if (field != null && !field.isBlank()) sources.add(new InstrumentSource(field, io == null ? "" : io));
    }

    public Optional<DataParameter> latestIgnitionParameter(String imei, String deviceTime, String serverTime) {
        return jdbc.query("""
                SELECT n.field_code, COALESCE(NULLIF(n.field_name, ''), n.field_code) AS label,
                       COALESCE(n.text_value, n.numeric_value::text, n.boolean_value::text, n.raw_value) AS display_value,
                       n.numeric_value, n.boolean_value, n.unit, n.source_io_id,
                       COALESCE(NULLIF(mapping.category, ''), NULLIF(n.category, ''), 'OTHER') AS category,
                       n.source_protocol, n.dictionary_code, n.device_model_id
                FROM telemetry_normalized n
                JOIN telemetry t ON t.id = n.telemetry_id AND t.imei = n.imei
                LEFT JOIN device_io_mappings mapping ON mapping.id = n.mapping_id
                WHERE n.imei = ? AND n.field_code = 'ignition'
                  AND (n.numeric_value IS NOT NULL OR n.boolean_value IS NOT NULL)
                  AND COALESCE(t.device_time, t.server_time) <= COALESCE(?::timestamptz, ?::timestamptz)
                  AND t.server_time <= ?::timestamptz
                ORDER BY COALESCE(t.device_time, t.server_time) DESC, t.server_time DESC, t.id DESC, n.id DESC
                LIMIT 1
                """, (rs, rowNum) -> new DataParameter(
                    rs.getString("field_code"), rs.getString("label"), rs.getString("display_value"),
                    rs.getObject("numeric_value", Double.class), rs.getObject("boolean_value", Boolean.class),
                    rs.getString("unit"), rs.getString("source_io_id"), rs.getString("category"),
                    rs.getString("source_protocol"), rs.getString("dictionary_code"),
                    rs.getObject("device_model_id", Long.class)
                ), imei, deviceTime, serverTime, serverTime).stream().findFirst();
    }

    public List<DataParameter> ioParameters(Long telemetryId, String imei) {
        return jdbc.query("""
                SELECT COALESCE(NULLIF(io_name, ''), 'IO ' || io_id) AS label,
                       COALESCE(real_value::text, numeric_value::text, raw_value, '-') AS display_value,
                       COALESCE(real_value, numeric_value) AS numeric_value,
                       unit, io_id, COALESCE(NULLIF(io_category, ''), 'OTHER') AS category, protocol
                FROM telemetry_io
                WHERE telemetry_id = ? AND imei = ?
                ORDER BY id
                """, (rs, rowNum) -> new DataParameter(
                    "io." + rs.getString("io_id"), rs.getString("label"), rs.getString("display_value"),
                    rs.getObject("numeric_value", Double.class), null, rs.getString("unit"),
                    rs.getString("io_id"), rs.getString("category"), rs.getString("protocol"), null, null
                ), telemetryId, imei);
    }

    public List<RecentEvent> events(String imei, Long companyId, Long beforeId, int limit) {
        String cursor = beforeId == null ? "" : """
                  AND (e.occurred_at, e.id) < (
                      SELECT anchor.occurred_at, anchor.id
                      FROM telemetry_events anchor
                      WHERE anchor.id = ?
                        AND anchor.imei = ?
                        AND (anchor.company_id IS NULL OR anchor.company_id = ?)
                      ORDER BY anchor.created_at DESC
                      LIMIT 1
                  )
                """;

        // telemetry_events is the canonical, self-contained event read model.
        // Read presentation data from the event row itself so a missing telemetry
        // packet or dictionary mapping can never suppress an otherwise valid event.
        String sql = """
                SELECT e.id,
                       CASE
                           WHEN e.event_io_id = '239' THEN
                               'Ignition ' || CASE
                                   WHEN LOWER(COALESCE(e.real_value::text, e.numeric_value::text,
                                                       e.raw_value, e.metadata ->> 'rawValue', '0'))
                                        IN ('1', 'true', 'on')
                                   THEN 'ON' ELSE 'OFF'
                               END
                           ELSE COALESCE(NULLIF(e.io_name, ''), NULLIF(e.title, ''),
                                         NULLIF(e.event_code, ''), 'Telemetry event')
                       END AS title,
                       CASE
                           WHEN NULLIF(e.message, '') IS NOT NULL THEN e.message
                           ELSE COALESCE(NULLIF(e.io_name, ''), NULLIF(e.title, ''),
                                         NULLIF(e.event_code, ''), 'Telemetry event')
                                || CASE
                                       WHEN COALESCE(e.real_value::text, e.numeric_value::text,
                                                     e.raw_value, e.metadata ->> 'rawValue') IS NULL
                                       THEN ''
                                       ELSE ' = ' || COALESCE(e.real_value::text, e.numeric_value::text,
                                                               e.raw_value, e.metadata ->> 'rawValue')
                                   END
                       END AS message,
                       COALESCE(NULLIF(e.severity, ''), 'INFO') AS severity,
                       e.occurred_at
                FROM telemetry_events e
                WHERE e.imei = ?
                  AND (e.company_id IS NULL OR e.company_id = ?)
                  AND (e.event_io_id IS NULL OR e.event_io_id NOT IN ('385', '548', '10500', '10828', '10829', '10831'))
                  %s
                ORDER BY e.occurred_at DESC, e.id DESC
                LIMIT ?
                """.formatted(cursor);

        Object[] parameters = beforeId == null
                ? new Object[]{imei, companyId, limit}
                : new Object[]{imei, companyId, beforeId, imei, companyId, limit};

        return jdbc.query(Objects.requireNonNull(sql), (rs, rowNum) -> new RecentEvent(
                rs.getLong("id"), rs.getString("title"), rs.getString("message"),
                rs.getString("severity"), rs.getString("occurred_at")
        ), parameters);
    }

    public Optional<String> configuration(Long deviceId, Long userId) {
        return jdbc.query("""
                SELECT configuration::text
                FROM telemetry_device_workspace_configs
                WHERE device_id = ? AND user_id = ?
                """, (rs, rowNum) -> rs.getString(1), deviceId, userId).stream().findFirst();
    }


    private static String valueOrDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    public record ScopedDevice(DeviceInfo info, Long companyId) {}
    public record VehicleResult(Long id, VehicleInfo info) {}
    public record LatestPacket(
            Long id, Long sequence, String serverTime, String deviceTime, String protocol, String channel, String dictionaryCode,
            Double latitude, Double longitude, Double speed, Integer angle,
            Integer altitude, Integer satellites, Double hdop, Integer priority,
            Integer eventIoId, String vehicleStatus, String ioDataJson
    ) {}
}
