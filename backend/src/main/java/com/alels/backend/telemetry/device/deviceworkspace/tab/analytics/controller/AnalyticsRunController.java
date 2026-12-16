package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.controller;

import java.util.List;
import java.util.UUID;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.alels.backend.serverops.shared.security.JwtUserContext;
import com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository.AnalyticsRunRepository.Entry;
import com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.service.AnalyticsRunService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/telemetry/devices/{deviceId}/workspace/analytics/runs")
public class AnalyticsRunController {
    private final AnalyticsRunService service;

    public AnalyticsRunController(AnalyticsRunService service) { this.service = service; }

    @PostMapping
    public AnalyticsRunService.Run create(Authentication auth, @PathVariable Long deviceId,
                                           @RequestBody AnalyticsRunService.Request request) throws JsonProcessingException {
        return service.create((JwtUserContext) auth.getPrincipal(), deviceId, request);
    }

    @GetMapping
    public List<Entry> list(Authentication auth, @PathVariable Long deviceId) {
        return service.list((JwtUserContext) auth.getPrincipal(), deviceId);
    }

    @GetMapping("/{id}")
    public JsonNode get(Authentication auth, @PathVariable Long deviceId, @PathVariable UUID id) throws JsonProcessingException {
        return service.get((JwtUserContext) auth.getPrincipal(), deviceId, id);
    }
}
