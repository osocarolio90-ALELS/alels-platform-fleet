package com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.alels.backend.serverops.shared.security.JwtUserContext;
import com.alels.backend.telemetry.device.repository.TelemetryDeviceRepository;
import com.alels.backend.telemetry.device.repository.TelemetryDeviceRepository.DeviceAccess;
import com.alels.backend.telemetry.device.deviceworkspace.tab.analytics.repository.AnalyticsRunRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AnalyticsRunService {
    public record Parameter(String field, String source, String unit) {}
    public record Request(String from, String to, int offsetMinutes, boolean separate, List<Parameter> parameters) {}
    public record Series(Parameter parameter, AnalyticsService.Result history) {}
    public record SummarySection(String title, String text) {}
    public record Run(UUID id, Request configuration, String algorithmVersion, List<Series> series,
                      String diagnosticConfidence, List<SummarySection> summary) {}

    private final AnalyticsService analytics;
    private final TelemetryDeviceRepository devices;
    private final AnalyticsRunRepository repository;
    private final ObjectMapper mapper;

    public AnalyticsRunService(AnalyticsService analytics, TelemetryDeviceRepository devices,
                               AnalyticsRunRepository repository, ObjectMapper mapper) {
        this.analytics = analytics;
        this.devices = devices;
        this.repository = repository;
        this.mapper = mapper;
    }

    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ, timeout = 12)
    public Run create(JwtUserContext user, Long deviceId, Request request) throws JsonProcessingException {
        var device = access(user, deviceId);
        var parameters = request.parameters();
        if (request.from() == null || request.to() == null || parameters == null || parameters.isEmpty()
                || parameters.size() > 8 || new HashSet<>(parameters).size() != parameters.size()
                || !List.of(0, 420, 480, 540).contains(request.offsetMinutes())) {
            throw invalid();
        }
        var evidence = new ArrayList<Series>();
        for (var parameter : parameters) {
            if (parameter == null || parameter.field() == null || parameter.source() == null || parameter.unit() == null) {
                throw invalid();
            }
            evidence.add(new Series(parameter, analytics.history(user, deviceId, request.from(), request.to(),
                parameter.field(), parameter.source(), parameter.unit())));
        }
        var findings = evidence.stream().map(series -> {
            var values = series.history();
            var parameter = series.parameter();
            return "%s (%s): %d valid timestamps, %d missing or conflicting, median %s.".formatted(
                parameter.field(), parameter.unit().isBlank() ? "unit unspecified" : parameter.unit(),
                values.validCount(), values.missingCount(), values.median() == null ? "unavailable" : values.median());
        }).toList();
        var summary = List.of(
            new SummarySection("Data & Graph Explanation", request.from() + " to " + request.to()
                + " (exclusive), based on original vehicle timestamps."),
            new SummarySection("Findings", String.join(" ", findings)),
            new SummarySection("Root Cause Analysis", "The available observations cannot confirm a cause."),
            new SummarySection("Impact & Risk", "Risk is undetermined without validated diagnostic evidence."),
            new SummarySection("Decision", "Review the recorded observations and associated device events."),
            new SummarySection("Solution & Recommendation", "Add relevant parameters if more evidence is needed."));
        var run = new Run(UUID.randomUUID(), request, "descriptive-v1", List.copyOf(evidence), "Insufficient Data", summary);
        repository.save(run.id(), device, user.userId(), Instant.parse(request.from()), Instant.parse(request.to()),
            mapper.writeValueAsString(run));
        return run;
    }

    @Transactional(readOnly = true)
    public List<AnalyticsRunRepository.Entry> list(JwtUserContext user, Long deviceId) {
        return repository.list(access(user, deviceId), user.userId());
    }

    @Transactional(readOnly = true)
    public JsonNode get(JwtUserContext user, Long deviceId, UUID id) throws JsonProcessingException {
        var snapshot = repository.get(access(user, deviceId), user.userId(), id).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return mapper.readTree(snapshot);
    }

    private DeviceAccess access(JwtUserContext user, Long deviceId) {
        return devices.accessById(deviceId, user.companyId(), user.normalizedRole())
            .filter(device -> device.companyId() != null && device.companyId() > 0)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid analysis configuration");
    }
}
