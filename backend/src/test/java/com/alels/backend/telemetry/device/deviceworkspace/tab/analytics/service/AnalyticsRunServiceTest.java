package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.alels.backend.serverops.shared.security.JwtUserContext;
import com.alels.backend.telemetry.device.repository.TelemetryDeviceRepository;

class AnalyticsRunServiceTest {
    private final JwtUserContext user = new JwtUserContext(11L, 22L, "CLIENT_USER", "test@example.test", 1);

    @Test
    void deniedDeviceCannotCreateListOrOpenSnapshots() {
        var service = new AnalyticsRunService(null, devices(Optional.empty()), null, null);
        var request = new AnalyticsRunService.Request("2026-12-09T03:42:15Z", "2026-12-09T03:42:50Z", 420,
            false, List.of(new AnalyticsRunService.Parameter("speed", "", "km/h")));
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> service.create(user, 33L, request)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> service.list(user, 33L)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
            () -> service.get(user, 33L, UUID.randomUUID())).getStatusCode());
    }

    @Test
    void repeatedParametersAreRejectedBeforeReadingTelemetry() {
        var service = new AnalyticsRunService(null,
            devices(Optional.of(new TelemetryDeviceRepository.DeviceAccess(33L, "123456789012345", 22L))), null, null);
        var parameter = new AnalyticsRunService.Parameter("speed", "", "km/h");
        var request = new AnalyticsRunService.Request("2026-12-09T03:42:15Z", "2026-12-09T03:42:50Z", 420,
            false, List.of(parameter, parameter));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
            () -> service.create(user, 33L, request)).getStatusCode());
    }

    private TelemetryDeviceRepository devices(Optional<TelemetryDeviceRepository.DeviceAccess> access) {
        return new TelemetryDeviceRepository(null) {
            @Override public Optional<DeviceAccess> accessById(Long id, Long company, String role) {
                assertEquals(33L, id);
                assertEquals(22L, company);
                return access;
            }
        };
    }
}
