package com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import com.alels.backend.serverops.shared.security.JwtUserContext;
import com.alels.backend.serverops.shared.audit.AuditLogService;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.DeleteDeviceHistoryRequest;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.DeleteDeviceHistoryResponse;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.SelectedEventsRequest;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.SelectedLogsRequest;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.SelectedRouteRange;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.SelectedRoutesRequest;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.SelectedTimeRange;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.dto.DeviceWorkspaceTripRouteDtos.TripEvent;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.repository.DeviceWorkspaceTripRouteRepository;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.repository.DeviceWorkspaceTripRouteRepository.TelemetryPoint;
import com.alels.backend.telemetry.device.deviceworkspace.tab.triproute.repository.DeviceWorkspaceTripRouteRepository.EnergyCostProfile;
import com.alels.backend.telemetry.device.repository.TelemetryDeviceRepository;
import com.alels.backend.telemetry.device.repository.TelemetryDeviceRepository.DeviceAccess;

class DeviceWorkspaceTripRouteServiceTest {
    private final TelemetryDeviceRepository deviceRepository = mock(TelemetryDeviceRepository.class);
    private final DeviceWorkspaceTripRouteRepository repository = mock(DeviceWorkspaceTripRouteRepository.class);
    private final AuditLogService auditLogService = mock(AuditLogService.class);
    private final DeviceWorkspaceTripRouteService service = new DeviceWorkspaceTripRouteService(deviceRepository, repository, auditLogService);
    private final JwtUserContext user = new JwtUserContext(7L, 20L, "CLIENTUSER", "user@example.test", 1L);

    @Test
    void allTripsUsesFullRecordedBounds() {
        authorized();
        Instant first = Instant.parse("2025-01-01T04:00:00Z");
        Instant last = Instant.parse("2026-08-12T05:00:00Z");
        when(repository.historyBounds("359000000000011"))
                .thenReturn(new DeviceWorkspaceTripRouteRepository.TimeWindow(first, last));

        service.allTrips(user, 11L);

        verify(repository).scanPoints(eq("359000000000011"), eq(first), eq(last), any(), any());
    }

    @Test
    void selectedLogsKeepSeparateTripsAcrossMonths() {
        authorized();
        String first = "2025-01-01T04:00:00Z", last = "2026-08-12T05:00:00Z";
        var request = new SelectedLogsRequest(List.of(
                new SelectedTimeRange(first, first), new SelectedTimeRange(last, last)), 0, 15, null);

        service.selectedLogs(user, 11L, request);

        verify(repository).selectedLogPoints("359000000000011", List.of(
                new DeviceWorkspaceTripRouteRepository.TimeWindow(Instant.parse(first), Instant.parse(first)),
                new DeviceWorkspaceTripRouteRepository.TimeWindow(Instant.parse(last), Instant.parse(last))), 0, 15);
    }

    @Test
    void rejectsDeviceOutsideAuthenticatedScope() {
        when(deviceRepository.accessById(99L, 20L, "CLIENTUSER")).thenReturn(Optional.empty());
        assertThrows(ResponseStatusException.class, () -> service.trips(
                user, 99L, "2026-08-01T00:00:00Z", "2026-08-02T00:00:00Z"));
    }

    @Test
    void rejectsMissingSelectedLogsRequestWithoutReadingTelemetry() {
        authorized();

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> service.selectedLogs(user, 11L, null));

        assertEquals(400, exception.getStatusCode().value());
        assertEquals("Select at least one Trip or Stop.", exception.getReason());
        verify(repository, never()).selectedLogCount(any(), any());
    }

    @Test
    void selectedLogsKeepsDefaultPageAndSize() {
        authorized();
        var request = new SelectedLogsRequest(List.of(new SelectedTimeRange(
                "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z")), null, null, null);

        var result = service.selectedLogs(user, 11L, request);

        assertEquals(0, result.page());
        assertEquals(50, result.size());
        verify(repository).selectedLogPoints(eq("359000000000011"), any(), eq(0), eq(50));
    }


    @Test
    void selectedLogsAcceptsSinglePacketZeroDurationSegment() {
        authorized();
        Instant at = Instant.parse("2026-08-11T08:00:00Z");
        when(repository.selectedLogCount(eq("359000000000011"), any())).thenReturn(1L);
        when(repository.selectedLogPoints(eq("359000000000011"), any(), eq(0), eq(15)))
                .thenReturn(List.of(point(1L, at, 0.0, 0.0)));

        var result = service.selectedLogs(user, 11L, new SelectedLogsRequest(
                List.of(new SelectedTimeRange(at.toString(), at.toString())), 0, 15, null));

        assertEquals(1L, result.totalRows());
    }

    @Test
    void carriesForwardRecentIgnitionWhenBufferedPacketOmitsIgnition() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(
                pointWithSignals(1L, start, 0.0, 1.0, "IDLE"),
                pointWithSignals(2L, start.plusSeconds(30), 20.0, null, "UNKNOWN"),
                pointWithSignals(3L, start.plusSeconds(60), 0.0, 1.0, "IDLE")
        ));

        var result = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");

        assertEquals(List.of("IDLE", "TRIP", "IDLE"),
                result.trips().stream().map(trip -> trip.type()).toList());
    }

    @Test
    void carriesForwardRecentSpeedWhenBufferedPacketOmitsSpeed() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(
                pointWithSignals(1L, start, 20.0, 1.0, "TRIP"),
                pointWithSignals(2L, start.plusSeconds(30), null, 1.0, "UNKNOWN"),
                pointWithSignals(3L, start.plusSeconds(60), 0.0, 1.0, "IDLE")
        ));

        var result = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");

        assertEquals(List.of("IDLE", "TRIP"),
                result.trips().stream().map(trip -> trip.type()).toList());
        assertEquals(30, result.trips().getLast().durationSeconds());
    }

    @Test
    void acceptsCustomRangeLongerThanThirtyOneDays() {
        authorized();
        Instant from = Instant.parse("2026-06-01T00:00:00Z");
        Instant to = Instant.parse("2026-08-02T00:00:00Z");
        service.trips(user, 11L, from.toString(), to.toString());
        verify(repository).scanPoints(eq("359000000000011"), eq(from), eq(to), any(), any());
    }

    @Test
    void createsNewHistoryCardForEveryStopIdleTripTransition() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(
                point(1L, start, 0.0, 0.0),
                point(2L, start.plusSeconds(30), 0.0, 1.0),
                point(3L, start.plusSeconds(60), 20.0, 1.0),
                point(4L, start.plusSeconds(120), 0.0, 1.0),
                point(5L, start.plusSeconds(180), 0.0, 0.0)
        ));

        var result = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");

        assertEquals(5, result.trips().size());
        assertEquals("STOP-5", result.trips().get(0).id());
        assertEquals("IDLE-4", result.trips().get(1).id());
        assertEquals("TRIP-3", result.trips().get(2).id());
        assertEquals("IDLE-2", result.trips().get(3).id());
        assertEquals("STOP-1", result.trips().get(4).id());
        assertEquals(0, result.routes().size());
    }

    @Test
    void summarizesFuelFromCanonicalFuelUsedAndFuelLevelFields() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(
                fuelPoint(1L, start, 10.0, 1.0, 80.0, 6.0, 100.0),
                fuelPoint(2L, start.plusSeconds(11), 20.0, 1.0, 79.9, 6.0, 100.02),
                fuelPoint(3L, start.plusSeconds(60), 30.0, 1.0, 79.6, 6.0, 100.2),
                fuelPoint(4L, start.plusSeconds(120), 20.0, 1.0, 79.5, 6.0, 100.3)
        ));

        var result = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");

        assertEquals(1, result.trips().size());
        assertEquals(0.3, result.trips().getFirst().fuelConsumption(), 0.001);
        assertEquals(80.0, result.trips().getFirst().fuelStart(), 0.001);
        assertEquals(79.5, result.trips().getFirst().fuelFinish(), 0.001);
    }

    @Test
    void fallsBackToFuelRateWhenFuelUsedCounterResetsInsideTrip() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(
                fuelPoint(1L, start, 10.0, 1.0, 80.0, 6.0, 10.0),
                fuelPoint(2L, start.plusSeconds(11), 20.0, 1.0, 79.9, 6.0, 9.9),
                fuelPoint(3L, start.plusSeconds(60), 30.0, 1.0, 79.6, 6.0, 9.95),
                fuelPoint(4L, start.plusSeconds(120), 20.0, 1.0, 79.5, 6.0, 10.0)
        ));

        var result = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");

        assertEquals(0.2, result.trips().getFirst().fuelConsumption(), 0.001);
    }

    @Test
    void preservesStopIdleTripHistoryInDeviceTimeOrder() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(
                point(1L, start, 20.0, 1.0),
                point(2L, start.plusSeconds(30), 0.0, 0.0),
                point(3L, start.plusSeconds(60), 0.0, 1.0),
                point(4L, start.plusSeconds(90), 15.0, 1.0),
                point(5L, start.plusSeconds(120), 0.0, 0.0)
        ));

        var result = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");

        assertEquals(List.of("STOP", "TRIP", "IDLE", "STOP", "TRIP"),
                result.trips().stream().map(trip -> trip.type()).toList());
    }

    @Test
    void keepsShortIdlePulseAsHistoryInsteadOfDiscardingIt() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(
                point(1L, start, 0.0, 1.0),
                point(2L, start.plusSeconds(5), 0.0, 1.0),
                point(3L, start.plusSeconds(10), 0.0, 0.0)
        ));

        var result = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");

        assertEquals(2, result.trips().size());
        assertEquals("STOP", result.trips().getFirst().type());
        assertEquals("IDLE", result.trips().getLast().type());
        assertEquals(5, result.trips().getLast().durationSeconds());
    }

    @Test
    void preservesSegmentsSeparatedByMoreThanThirtyMinutes() {
        authorized();
        Instant start = Instant.parse("2025-08-15T08:00:00Z");
        mockTripPoints(List.of(
                point(1L, start, 10.0, 1.0),
                point(2L, start.plusSeconds(11), 20.0, 1.0),
                point(3L, start.plusSeconds(60), 10.0, 1.0),
                point(4L, start.plusSeconds(32 * 60), 0.0, 0.0),
                point(5L, start.plusSeconds(33 * 60), 0.0, 0.0)
        ));

        var result = service.trips(user, 11L, "2025-08-15T00:00:00Z", "2025-08-16T00:00:00Z");

        assertEquals(2, result.trips().size());
        assertEquals("STOP-4", result.trips().get(0).id());
        assertEquals("STOP", result.trips().get(0).type());
        assertEquals("COMPLETED", result.trips().get(0).status());
        assertEquals("TRIP-1", result.trips().get(1).id());
        assertEquals("TRIP", result.trips().get(1).type());
        assertEquals("COMPLETED", result.trips().get(1).status());
    }

    @Test
    void preservesDelayedFinalSegmentInsteadOfHidingIt() {
        authorized();
        Instant start = Instant.parse("2025-08-15T08:00:00Z");
        mockTripPoints(List.of(
                point(1L, start, 10.0, 1.0),
                point(2L, start.plusSeconds(11), 20.0, 1.0),
                point(3L, start.plusSeconds(60), 10.0, 1.0)
        ));

        var result = service.trips(user, 11L, "2025-08-15T00:00:00Z", "2025-08-16T00:00:00Z");

        assertEquals(1, result.trips().size());
        assertEquals("TRIP-1", result.trips().get(0).id());
        assertEquals("COMPLETED", result.trips().get(0).status());
    }

    @Test
    void exposesFirstStopPacketImmediatelyAfterLongGap() {
        authorized();
        Instant start = Instant.parse("2025-08-15T08:00:00Z");
        mockTripPoints(List.of(
                point(1L, start, 10.0, 1.0),
                point(2L, start.plusSeconds(11), 20.0, 1.0),
                point(3L, start.plusSeconds(60), 10.0, 1.0),
                point(4L, start.plusSeconds(32 * 60), 0.0, 0.0)
        ));

        var result = service.trips(user, 11L, "2025-08-15T00:00:00Z", "2025-08-16T00:00:00Z");

        assertEquals(2, result.trips().size());
        assertEquals("STOP-4", result.trips().get(0).id());
        assertEquals("STOP", result.trips().get(0).type());
        assertEquals(0, result.trips().get(0).durationSeconds());
    }

    @Test
    void streamsMoreThanLegacyFiftyThousandPointLimitWithoutPayloadTooLarge() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        List<TelemetryPoint> points = LongStream.rangeClosed(1, 60_001)
                .mapToObj(id -> point(id, start.plusSeconds(id), 20.0, 1.0))
                .toList();
        mockTripPoints(points);

        var result = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T23:59:59Z");

        assertEquals(1, result.trips().size());
        assertEquals("TRIP", result.trips().getFirst().type());
        assertEquals(0, result.routes().size());
    }

    @Test
    void keepsInProgressTripIdentityStableWhenNewTelemetryArrives() {
        authorized();
        Instant start = Instant.now().minusSeconds(120);
        mockTripPoints(List.of(
                point(100L, start, 10.0, 1.0),
                point(101L, start.plusSeconds(11), 20.0, 1.0),
                point(102L, start.plusSeconds(60), 25.0, 1.0)
        ));
        var first = service.trips(user, 11L, start.minusSeconds(10).toString(), Instant.now().plusSeconds(10).toString());

        mockTripPoints(List.of(
                point(100L, start, 10.0, 1.0),
                point(101L, start.plusSeconds(11), 20.0, 1.0),
                point(102L, start.plusSeconds(60), 25.0, 1.0),
                point(103L, Instant.now().minusSeconds(1), 22.0, 1.0)
        ));
        var refreshed = service.trips(user, 11L, start.minusSeconds(10).toString(), Instant.now().plusSeconds(10).toString());

        assertEquals("TRIP-100", first.trips().getFirst().id());
        assertEquals("TRIP-100", refreshed.trips().getFirst().id());
        assertEquals("IN_PROGRESS", refreshed.trips().getFirst().status());
    }

    @Test
    void loadsOnlySelectedRouteGeometryAndKeepsItBounded() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        doAnswer(invocation -> {
            BiConsumer<String, TelemetryPoint> consumer = invocation.getArgument(2);
            LongStream.rangeClosed(1, 5_000).forEach(id -> consumer.accept(
                    "TRIP-1", point(id, start.plusSeconds(id), 20.0, 1.0)));
            return null;
        }).when(repository).scanSelectedRoutePoints(eq("359000000000011"), any(), any());

        var result = service.selectedRoutes(user, 11L, new SelectedRoutesRequest(List.of(
                new SelectedRouteRange("TRIP-1", start.toString(), start.plusSeconds(6_000).toString())
        )));

        assertEquals(1, result.routes().size());
        assertEquals("TRIP-1", result.routes().getFirst().tripId());
        assertEquals(true, result.routes().getFirst().track().size() <= 2_000);
    }

    @Test
    void returnsEventsAcrossAllSelectedTripAndStopRanges() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        List<TripEvent> events = List.of(
                new TripEvent(1L, 10L, "Ignition", "Ignition = 1", "INFO", start.plusSeconds(10).toString(), -6.2, 106.8, 0.0),
                new TripEvent(2L, 20L, "Door", "Door = 1", "INFO", start.plusSeconds(120).toString(), -6.3, 106.9, 0.0)
        );
        when(repository.selectedEvents(eq("359000000000011"), eq(20L), any())).thenReturn(events);

        var result = service.selectedEvents(user, 11L, new SelectedEventsRequest(List.of(
                new SelectedTimeRange(start.toString(), start.plusSeconds(60).toString()),
                new SelectedTimeRange(start.plusSeconds(90).toString(), start.plusSeconds(180).toString())
        )));

        assertEquals(2, result.size());
        assertEquals("Ignition", result.getFirst().title());
        assertEquals("Door", result.getLast().title());
    }

    @Test
    void paginatesRawDeviceLogsWithoutTripSegmentation() {
        authorized();
        Instant received = Instant.parse("2026-08-15T10:00:00Z");
        List<TelemetryPoint> points = LongStream.rangeClosed(1, 11)
                .mapToObj(id -> point(id, received.minusSeconds(id), 0.0, 0.0))
                .toList();
        when(repository.logPoints(eq("359000000000011"), any(), any(), eq(null), eq(null), eq(11)))
                .thenReturn(points);
        when(repository.latestTelemetryId(eq("359000000000011"), any(), any())).thenReturn(99L);

        var result = service.logs(user, 11L, "2026-08-15T00:00:00Z", "2026-08-16T00:00:00Z",
                null, null, 10);

        assertEquals(true, result.hasMore());
        assertEquals(10L, result.nextBeforeId());
        assertEquals(points.get(9).receivedAt().toString(), result.nextBeforeTime());
        assertEquals(99L, result.latestTelemetryId());
    }

    @Test
    void startsNewHistoryCardAfterOfflineGapEvenWhenStateIsTheSame() {
        authorized();
        Instant start = Instant.parse("2026-08-15T08:40:07Z");
        mockTripPoints(List.of(
                point(699L, start, 0.0, 0.0),
                point(700L, start.plusSeconds(60), 0.0, 0.0),
                point(738L, start.plusSeconds(67 * 60 + 54), 0.0, 0.0)
        ));

        var result = service.trips(user, 11L, "2026-08-15T08:00:00Z", "2026-08-15T10:00:00Z");

        assertEquals(2, result.trips().size());
        assertEquals("STOP-738", result.trips().getFirst().id());
        assertEquals("STOP-699", result.trips().getLast().id());
    }

    @Test
    void operationCostFallsBackToFuelCostWhenRoadCostIsUnavailable() {
        authorized();
        when(repository.vehicleEnergyCostProfile(11L, 20L))
                .thenReturn(Optional.of(new EnergyCostProfile(10_000.0, "IDR")));
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(
                fuelPoint(1L, start, 10.0, 1.0, 80.0, 6.0, 100.0),
                fuelPoint(2L, start.plusSeconds(60), 20.0, 1.0, 79.5, 6.0, 100.5)
        ));

        var result = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");

        var trip = result.trips().getFirst();
        assertEquals(5_000.0, trip.fuelCost(), 0.001);
        assertEquals(null, trip.roadCost());
        assertEquals(trip.fuelCost(), trip.operationCost());
        assertEquals("IDR", trip.costCurrency());
    }

    @Test
    void rejectsPermanentHistoryDeletionForClientUser() {
        assertThrows(ResponseStatusException.class, () -> service.deleteAllHistory(
                user, 11L, historyDeletion("359000000000011")));
        verify(repository, never()).deleteAllHistory(any(), any(), any());
    }

    @Test
    void rejectsPermanentHistoryDeletionWhenImeiConfirmationDoesNotMatch() {
        JwtUserContext admin = new JwtUserContext(8L, 20L, "OWNER", "admin@example.test", 1L);
        when(deviceRepository.accessById(11L, 20L, "OWNER"))
                .thenReturn(Optional.of(new DeviceAccess(11L, "359000000000011", 20L)));
        assertThrows(ResponseStatusException.class, () -> service.deleteAllHistory(
                admin, 11L, historyDeletion("wrong-imei")));
        verify(repository, never()).deleteAllHistory(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUPERADMIN", "OWNER"})
    void permanentlyDeletesScopedHistoryForAuthorizedRoleAndWritesAuditLog(String role) {
        JwtUserContext admin = new JwtUserContext(8L, 20L, role, "authorized@example.test", 1L);
        when(deviceRepository.accessById(11L, 20L, role))
                .thenReturn(Optional.of(new DeviceAccess(11L, "359000000000011", 20L)));
        var deletion = new DeleteDeviceHistoryResponse("359000000000011", "2026-08-15T10:00:00Z",
                10, 20, 30, 0, 0, 0, 0, 0);
        when(repository.deleteAllHistory(eq("359000000000011"), eq(List.of(new DeviceWorkspaceTripRouteRepository.TimeWindow(Instant.parse("2026-08-01T00:00:00Z"), Instant.parse("2026-08-02T00:00:00Z")))), any())).thenReturn(deletion);

        var result = service.deleteAllHistory(admin, 11L, historyDeletion("359000000000011"));

        assertEquals(60, result.totalDeletedRows());
        verify(auditLogService).logTelemetryHistoryDeletion(8L, 20L, "359000000000011", 60);
    }


    @Test
    void rejectsPermanentHistoryDeletionForAdmin() {
        JwtUserContext admin = new JwtUserContext(8L, 20L, "ADMIN", "admin@example.test", 1L);
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.deleteAllHistory(admin, 11L, historyDeletion("359000000000011")));
        assertEquals(403, error.getStatusCode().value());
        verify(repository, never()).deleteAllHistory(any(), any(), any());
    }

    @Test
    void rejectsPermanentHistoryDeletionWithoutExplicitRanges() {
        JwtUserContext admin = new JwtUserContext(8L, 20L, "OWNER", "owner@example.test", 1L);
        when(deviceRepository.accessById(11L, 20L, "OWNER"))
                .thenReturn(Optional.of(new DeviceAccess(11L, "359000000000011", 20L)));
        var error = assertThrows(ResponseStatusException.class, () -> service.deleteAllHistory(
                admin, 11L, new DeleteDeviceHistoryRequest("359000000000011", null)));
        assertEquals(400, error.getStatusCode().value());
        verify(repository, never()).deleteAllHistory(any(), any(), any());
    }

    private DeleteDeviceHistoryRequest historyDeletion(String imei) {
        return new DeleteDeviceHistoryRequest(imei, List.of(new SelectedTimeRange(
                "2026-08-01T00:00:00Z", "2026-08-02T00:00:00Z")));
    }

    private void mockTripPoints(List<TelemetryPoint> points) {
        doAnswer(invocation -> {
            Consumer<TelemetryPoint> consumer = invocation.getArgument(4);
            points.forEach(consumer);
            return null;
        }).when(repository).scanPoints(eq("359000000000011"), any(), any(), any(), any());
    }

    @Test
    void journeyIncludesBothIdleIntervalsAndChargesTransitionFuelExactlyOnce() {
        authorized();
        when(repository.vehicleEnergyCostProfile(11L, 20L)).thenReturn(Optional.of(new EnergyCostProfile(10_000.0, "IDR")));
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(
                fuelPoint(1L, start, 20, 1.0, 80.0, 6.0, 100.0),
                fuelPoint(2L, start.plusSeconds(60), 0, 1.0, 79.0, 6.0, 101.0),
                fuelPoint(3L, start.plusSeconds(120), 20, 1.0, 78.5, 6.0, 101.5),
                fuelPoint(4L, start.plusSeconds(180), 0, 1.0, 77.0, 6.0, 103.0),
                fuelPoint(5L, start.plusSeconds(240), 0, 0.0, 76.3, 0.0, 103.7),
                fuelPoint(6L, start.plusSeconds(300), 0, 0.0, 76.2, 0.0, 103.8)));

        var response = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");
        assertEquals(5, response.trips().size()); // Existing phase history remains compatible.
        assertEquals(2, response.journeys().size());
        var stop = response.journeys().getFirst();
        var journey = response.journeys().getLast();
        assertEquals("STOP", stop.trip().type());
        assertEquals("TRIP", journey.trip().type());
        assertEquals(240, journey.trip().durationSeconds());
        assertEquals(3.7, journey.trip().fuelConsumption(), 0.001);
        assertEquals(37_000.0, journey.trip().fuelCost(), 0.001);
        assertEquals(2, journey.idleDetails().size());
        assertEquals(List.of(60L, 60L), journey.idleDetails().stream().map(idle -> idle.durationSeconds()).toList());
        assertEquals(0.5, journey.idleDetails().getFirst().fuelConsumption(), 0.001);
        assertEquals(5_000.0, journey.idleDetails().getFirst().fuelCost(), 0.001);
        assertEquals(0.7, journey.idleDetails().getLast().fuelConsumption(), 0.001);
        assertEquals(7_000.0, journey.idleDetails().getLast().fuelCost(), 0.001);
        assertEquals(3.8, journey.trip().fuelConsumption() + stop.trip().fuelConsumption(), 0.001);
        assertEquals(journey.trip().endTime(), stop.trip().startTime());
    }

    @Test
    void initialIdleBelongsToFollowingEngineOnJourneyAndStopsSeparateJourneys() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(point(1L, start, 0, 1), point(2L, start.plusSeconds(30), 0, 1),
                point(3L, start.plusSeconds(60), 20, 1), point(4L, start.plusSeconds(120), 0, 0),
                point(5L, start.plusSeconds(180), 20, 1)));
        var response = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");
        assertEquals(List.of("TRIP", "STOP", "TRIP"), response.journeys().stream().map(item -> item.trip().type()).toList());
        var earliest = response.journeys().getLast();
        assertEquals(start.toString(), earliest.trip().startTime());
        assertEquals(1, earliest.idleDetails().size());
        assertEquals(60, earliest.idleDetails().getFirst().durationSeconds());
        assertEquals(null, earliest.idleDetails().getFirst().fuelConsumption());
        assertEquals(null, earliest.idleDetails().getFirst().fuelCost());
    }

    @Test
    void offlineGapNeverBecomesIdleTimeOrFuelConsumption() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(fuelPoint(1L, start, 0, 1.0, 80.0, null, 100.0),
                fuelPoint(2L, start.plusSeconds(60), 0, 1.0, 79.0, null, 100.1),
                fuelPoint(3L, start.plusSeconds(2000), 20, 1.0, 75.0, null, 105.0),
                fuelPoint(4L, start.plusSeconds(2060), 20, 1.0, 74.0, null, 106.0)));
        var response = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");
        assertEquals(2, response.journeys().size());
        assertEquals(60, response.journeys().getLast().idleDetails().getFirst().durationSeconds());
        assertEquals(0.1, response.journeys().getLast().trip().fuelConsumption(), 0.001);
        assertEquals(1.0, response.journeys().getFirst().trip().fuelConsumption(), 0.001);
    }

    @Test
    void rateBasedIdleAndJourneyUseTheSameExistingFuelAccumulator() {
        authorized();
        when(repository.vehicleEnergyCostProfile(11L, 20L)).thenReturn(Optional.of(new EnergyCostProfile(10_000.0, "IDR")));
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(fuelPoint(1L, start, 20, 1.0, 80.0, 6.0, null),
                fuelPoint(2L, start.plusSeconds(60), 0, 1.0, 79.0, 6.0, null),
                fuelPoint(3L, start.plusSeconds(120), 0, 0.0, 78.0, 6.0, null)));
        var journey = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z").journeys().getLast();
        assertEquals(0.2, journey.trip().fuelConsumption(), 0.001);
        assertEquals(0.1, journey.idleDetails().getFirst().fuelConsumption(), 0.001);
        assertEquals(1_000.0, journey.idleDetails().getFirst().fuelCost(), 0.001);
    }

    @Test
    void activeIdleOnlyJourneyKeepsItsRealInProgressStatusAndNoInventedPrice() {
        authorized();
        Instant start = Instant.now().minusSeconds(120);
        mockTripPoints(List.of(fuelPoint(1L, start, 0, 1.0, 80.0, null, 100.0),
                fuelPoint(2L, start.plusSeconds(60), 0, 1.0, 79.0, null, 100.1)));
        var journey = service.trips(user, 11L, start.minusSeconds(1).toString(), Instant.now().toString()).journeys().getFirst();
        assertEquals("TRIP", journey.trip().type());
        assertEquals("IN_PROGRESS", journey.trip().status());
        assertEquals("IN_PROGRESS", journey.idleDetails().getFirst().status());
        assertEquals(null, journey.idleDetails().getFirst().fuelCost());
        assertEquals(0.1, journey.idleDetails().getFirst().fuelConsumption(), 0.001);
    }

    @Test
    void journeyCounterResetUsesExistingRateFallbackWithoutNegativeFuel() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(fuelPoint(1L, start, 20, 1.0, 80.0, 6.0, 100.0),
                fuelPoint(2L, start.plusSeconds(60), 0, 1.0, 79.0, 6.0, 99.0),
                fuelPoint(3L, start.plusSeconds(120), 0, 0.0, 78.0, 6.0, 99.1)));
        var journey = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z").journeys().getLast();
        assertEquals(0.2, journey.trip().fuelConsumption(), 0.001);
        assertEquals(0.1, journey.idleDetails().getFirst().fuelConsumption(), 0.001);
    }

    @Test
    void unresolvedStateDoesNotInventAStopOrEngineOnJourney() {
        authorized();
        Instant start = Instant.parse("2026-08-11T08:00:00Z");
        mockTripPoints(List.of(pointWithSignals(1L, start, null, null, "UNKNOWN"),
                pointWithSignals(2L, start.plusSeconds(60), null, null, "UNKNOWN")));
        var result = service.trips(user, 11L, "2026-08-11T00:00:00Z", "2026-08-12T00:00:00Z");
        assertEquals(0, result.trips().size());
        assertEquals(0, result.journeys().size());
    }

    private void authorized() {
        when(deviceRepository.accessById(11L, 20L, "CLIENTUSER"))
                .thenReturn(Optional.of(new DeviceAccess(11L, "359000000000011", 20L)));
    }

    private TelemetryPoint point(Long id, Instant time, double speed, double ignition) {
        return pointWithNullableIgnition(id, time, speed, ignition);
    }

    private TelemetryPoint pointWithSignals(Long id, Instant time, Double speed, Double ignition, String vehicleStatus) {
        return new TelemetryPoint(id, time, time, -6.19 + id / 10_000.0, 106.82 + id / 10_000.0,
                speed, 10, 12, 10, 0.8, "TELTONIKA_CODEC8E", "GSM", "Karina",
                vehicleStatus, ignition, speed != null && speed > 0 ? 1.0 : 0.0);
    }

    private TelemetryPoint fuelPoint(Long id, Instant time, double speed, Double ignition,
                                     Double fuelLevel, Double fuelRate, Double fuelUsed) {
        return new TelemetryPoint(id, time, time, -6.19 + id / 10_000.0, 106.82 + id / 10_000.0,
                speed, 10, 12, 10, 0.8, "TELTONIKA_CODEC8E", "GSM", "Karina",
                canonicalVehicleStatus(speed, ignition), ignition, speed > 0 ? 1.0 : 0.0,
                fuelLevel, fuelRate, fuelUsed, null);
    }

    private TelemetryPoint pointWithNullableIgnition(Long id, Instant time, double speed, Double ignition) {
        return new TelemetryPoint(id, time, time, -6.19 + id / 10_000.0, 106.82 + id / 10_000.0,
                speed, 10, 12, 10, 0.8, "TELTONIKA_CODEC8E", "GSM", "Karina",
                canonicalVehicleStatus(speed, ignition), ignition, speed > 0 ? 1.0 : 0.0);
    }

    private String canonicalVehicleStatus(double speed, Double ignition) {
        if (ignition != null && ignition > 0 && speed > 5.0) return "TRIP";
        if (ignition != null && ignition > 0) return "IDLE";
        return "STOP";
    }
}
