package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.service;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.alels.backend.serverops.shared.security.JwtUserContext;
import com.alels.backend.telemetry.device.repository.TelemetryDeviceRepository;
import com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository.AnalyticsRepository;

class AnalyticsServiceTest {
    private final StubDevices devices = new StubDevices();
    private final StubHistory history = new StubHistory();
    private final AnalyticsService service = new AnalyticsService(devices, history);
    private final JwtUserContext user = new JwtUserContext(5L, 7L, "CLIENT_USER", "user@example.test", 1);
    private static final String FROM = "2026-01-01T00:00:00Z", TO = "2026-01-02T00:00:00Z";

    @Test void inaccessibleDeviceReturnsNotFoundWithoutReadingHistory() {
        var error = assertThrows(ResponseStatusException.class,
                () -> service.history(user, 99L, FROM, TO, "speed", "", "km/h"));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        assertEquals(0, history.calls);
    }

    @Test void authorizedHistoryUsesResolvedCompanyAndImei() {
        devices.access = Optional.of(new TelemetryDeviceRepository.DeviceAccess(2L, "123456789012345", 7L));
        var result = service.history(user, 2L, FROM, TO, "speed", "", "km/h");
        assertEquals(1, result.validCount());
        assertEquals(12.0, result.median());
        assertEquals(7L, history.company);
        assertEquals("123456789012345", history.imei);
        assertEquals(2L, devices.requestedId);
        assertEquals(7L, devices.requestedCompany);
    }

    @Test void rejectsInvalidWindowBeforeQueryingHistory() {
        devices.access = Optional.of(new TelemetryDeviceRepository.DeviceAccess(2L, "123456789012345", 7L));
        var error = assertThrows(ResponseStatusException.class,
                () -> service.history(user, 2L, TO, FROM, "speed", "", "km/h"));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals(0, history.calls);
    }

    @Test void eventsAreScopedToResolvedDeviceCompanyAndImei() {
        devices.access = Optional.of(new TelemetryDeviceRepository.DeviceAccess(2L, "123456789012345", 7L));
        assertEquals(List.of(), service.events(user, 2L, FROM, TO));
        assertEquals(7L, history.company);
        assertEquals(2L, history.device);
        assertEquals("123456789012345", history.imei);
    }

    @Test void inaccessibleDeviceCannotReadEvents() {
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.events(user, 99L, FROM, TO)).getStatusCode());
        assertEquals(0, history.calls);
    }

    @Test void relationshipUsesOnlyAlignedAuthorizedHistory() {
        devices.access = Optional.of(new TelemetryDeviceRepository.DeviceAccess(2L, "123456789012345", 7L));
        history.relationshipMode = true;
        var result = service.relationship(user, 2L, FROM, TO, "speed", "", "km/h",
                "rpm", "", "rpm", 0);
        assertEquals(3, result.pairedCount());
        assertEquals(1.0, result.pearson(), 0.000001);
        assertEquals(2, history.calls);
        assertEquals(7L, history.company);
    }

    @Test void relationshipRejectsDuplicateSelection() {
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.relationship(user, 2L, FROM, TO, "speed", "", "km/h",
                        "speed", "", "km/h", 30)).getStatusCode());
        assertEquals(0, history.calls);
    }

    private static final class StubDevices extends TelemetryDeviceRepository {
        Optional<DeviceAccess> access = Optional.empty();
        Long requestedId, requestedCompany;
        StubDevices() { super(null); }
        @Override public Optional<DeviceAccess> accessById(Long id, Long company, String role) {
            requestedId = id; requestedCompany = company;
            return access;
        }
    }

    private static final class StubHistory extends AnalyticsRepository {
        int calls;
        boolean relationshipMode;
        Long company, device;
        String imei;
        StubHistory() { super(null); }
        @Override public List<Point> history(Long company, String imei, Instant from, Instant to,
                                               String field, String source, String unit) {
            calls++; this.company = company; this.imei = imei;
            if (relationshipMode) return List.of(new Point(FROM, 1.0),
                    new Point("2026-01-01T00:00:10Z", 2.0), new Point("2026-01-01T00:00:20Z", 3.0));
            return List.of(new Point(FROM, 12.0));
        }
        @Override public List<Event> events(Long company, Long device, String imei, Instant from, Instant to) {
            calls++; this.company = company; this.device = device; this.imei = imei;
            return List.of();
        }
    }
}
