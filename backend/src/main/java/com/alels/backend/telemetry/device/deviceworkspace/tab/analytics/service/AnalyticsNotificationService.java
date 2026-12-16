package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.service;

import java.time.DateTimeException;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import com.alels.backend.serverops.shared.security.JwtUserContext;
import com.alels.backend.telemetry.device.repository.TelemetryDeviceRepository;
import com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository.AnalyticsNotificationRepository;
import com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository.AnalyticsNotificationRepository.Notification;

@Service
public class AnalyticsNotificationService {
    private final TelemetryDeviceRepository devices;
    private final AnalyticsNotificationRepository repository;
    public AnalyticsNotificationService(TelemetryDeviceRepository devices, AnalyticsNotificationRepository repository) {
        this.devices = devices; this.repository = repository;
    }

    public record Page(List<Notification> notifications, long unreadCount, boolean hasMore) {}

    @Transactional(readOnly = true)
    public Page list(JwtUserContext user, Long deviceId) {
        var device = access(user, deviceId);
        var rows = repository.list(device.companyId(), device.id(), device.imei(), user.userId(), 51);
        return new Page(rows.stream().limit(50).toList(),
                repository.unreadCount(device.companyId(), device.id(), device.imei(), user.userId()), rows.size() > 50);
    }

    @Transactional
    public void markRead(JwtUserContext user, Long deviceId, long eventId, String createdAt) {
        var device = access(user, deviceId);
        Instant timestamp;
        try { timestamp = Instant.parse(createdAt); }
        catch (DateTimeException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid event timestamp"); }
        if (eventId <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid event identifier");
        repository.markRead(device.companyId(), device.id(), device.imei(), user.userId(), eventId, timestamp);
    }

    @Transactional
    public int markAllRead(JwtUserContext user, Long deviceId) {
        var device = access(user, deviceId);
        return repository.markAllRead(device.companyId(), device.id(), device.imei(), user.userId());
    }

    private TelemetryDeviceRepository.DeviceAccess access(JwtUserContext user, Long deviceId) {
        if (user.userId() == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        var device = devices.accessById(deviceId, user.companyId(), user.normalizedRole())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (device.companyId() == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return device;
    }
}
