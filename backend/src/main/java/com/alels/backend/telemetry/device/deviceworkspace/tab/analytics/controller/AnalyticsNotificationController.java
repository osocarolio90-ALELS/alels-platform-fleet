package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.controller;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import com.alels.backend.serverops.shared.security.JwtUserContext;
import com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.service.AnalyticsNotificationService;

@RestController
@RequestMapping("/api/telemetry/devices/{deviceId}/workspace/analytics/notifications")
public class AnalyticsNotificationController {
    private final AnalyticsNotificationService service;
    public AnalyticsNotificationController(AnalyticsNotificationService service) { this.service = service; }

    @GetMapping
    public AnalyticsNotificationService.Page list(Authentication auth, @PathVariable Long deviceId) {
        return service.list((JwtUserContext) auth.getPrincipal(), deviceId);
    }

    @PostMapping("/{eventId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(Authentication auth, @PathVariable Long deviceId, @PathVariable long eventId,
                         @RequestParam String createdAt) {
        service.markRead((JwtUserContext) auth.getPrincipal(), deviceId, eventId, createdAt);
    }

    @PostMapping("/read-all")
    public Map<String, Integer> markAllRead(Authentication auth, @PathVariable Long deviceId) {
        return Map.of("marked", service.markAllRead((JwtUserContext) auth.getPrincipal(), deviceId));
    }
}
