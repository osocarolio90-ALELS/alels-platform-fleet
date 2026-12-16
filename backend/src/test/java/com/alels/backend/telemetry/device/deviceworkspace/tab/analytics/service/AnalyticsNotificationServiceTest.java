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
import com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository.AnalyticsNotificationRepository;

class AnalyticsNotificationServiceTest {
    private final StubDevices devices = new StubDevices();
    private final StubNotifications notifications = new StubNotifications();
    private final AnalyticsNotificationService service = new AnalyticsNotificationService(devices, notifications);
    private final JwtUserContext user = new JwtUserContext(9L, 7L, "CLIENT_USER", "user@example.test", 1);

    @Test void deniedDeviceNeverReadsOrWritesNotifications() {
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.list(user, 42L)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.markAllRead(user, 42L)).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.markRead(user, 42L, 3L, "2026-01-01T00:00:00Z")).getStatusCode());
        assertEquals(0, notifications.calls);
    }

    @Test void listAndReadUseAuthorizedCompanyDeviceImeiAndUser() {
        devices.access = Optional.of(new TelemetryDeviceRepository.DeviceAccess(2L, "123456789012345", 7L));
        assertEquals(0, service.list(user, 2L).unreadCount());
        service.markRead(user, 2L, 3L, "2026-01-01T00:00:00Z");
        assertEquals(1, service.markAllRead(user, 2L));
        assertEquals(7L, notifications.company);
        assertEquals(2L, notifications.device);
        assertEquals(9L, notifications.user);
        assertEquals("123456789012345", notifications.imei);
    }

    @Test void rejectsMalformedEventTimeBeforeWrite() {
        devices.access = Optional.of(new TelemetryDeviceRepository.DeviceAccess(2L, "123456789012345", 7L));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.markRead(user, 2L, 3L, "bad")).getStatusCode());
        assertEquals(0, notifications.calls);
    }

    private static final class StubDevices extends TelemetryDeviceRepository {
        Optional<DeviceAccess> access = Optional.empty();
        StubDevices() { super(null); }
        @Override public Optional<DeviceAccess> accessById(Long id, Long company, String role) { return access; }
    }

    private static final class StubNotifications extends AnalyticsNotificationRepository {
        int calls;
        Long company, device, user;
        String imei;
        StubNotifications() { super(null); }
        private void capture(Long company, Long device, String imei, Long user) {
            calls++; this.company = company; this.device = device; this.imei = imei; this.user = user;
        }
        @Override public List<Notification> list(Long company, Long device, String imei, Long user, int limit) {
            capture(company, device, imei, user); return List.of();
        }
        @Override public long unreadCount(Long company, Long device, String imei, Long user) {
            capture(company, device, imei, user); return 0;
        }
        @Override public void markRead(Long company, Long device, String imei, Long user, long eventId, Instant createdAt) {
            capture(company, device, imei, user);
        }
        @Override public int markAllRead(Long company, Long device, String imei, Long user) {
            capture(company, device, imei, user); return 1;
        }
    }
}
