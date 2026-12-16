package com.alels.backend.telemetry.assignment.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.alels.backend.serverops.shared.security.JwtUserContext;
import com.alels.backend.telemetry.assignment.dto.AssignmentDtos.*;
import com.alels.backend.telemetry.assignment.repository.AssignmentRepository;

class AssignmentServiceTest {
    private final AssignmentRepository repository = mock(AssignmentRepository.class);
    private final AssignmentService service = new AssignmentService(repository);
    private final JwtUserContext owner = new JwtUserContext(7L, 10L, "OWNER", "owner@example.test", 1L);
    private final SwitchBinding oldDriver = new SwitchBinding("MANUAL", 31L, 101L, "111", 501L, 11L);

    @Test
    void previewIsReadOnlyAndConfirmedDriverMoveUsesTargetCompany() {
        authorize(owner, 102L, 10L);
        authorize(owner, 101L, 11L);
        when(repository.driverCompanyId(501L)).thenReturn(Optional.of(11L));
        when(repository.switchBindings(SwitchAsset.DRIVER, 102L, 501L)).thenReturn(List.of(oldDriver));
        when(repository.activeVehicleId(102L)).thenReturn(Optional.of(601L));

        var preview = service.previewSwitch(owner, 102L, SwitchAsset.DRIVER, 501L);
        assertEquals(List.of(oldDriver), preview.bindings());
        verify(repository, never()).removeDriverManual(anyLong(), anyLong());

        service.switchAsset(owner, 102L, SwitchAsset.DRIVER, new SwitchRequest(501L, preview));

        var ordered = inOrder(repository);
        ordered.verify(repository).removeDriverManual(31L, 7L);
        ordered.verify(repository).createDriverManual(new DriverManualAssignmentRequest(10L, 601L, 102L, 501L, null), 7L);
    }

    @Test
    void stalePreviewDoesNotReleaseOrAssignDriver() {
        authorize(owner, 102L, 10L);
        authorize(owner, 101L, 11L);
        when(repository.driverCompanyId(501L)).thenReturn(Optional.of(11L));
        when(repository.switchBindings(SwitchAsset.DRIVER, 102L, 501L)).thenReturn(List.of(oldDriver));
        var stale = new SwitchPreview(null, List.of());
        var error = assertThrows(ResponseStatusException.class,
                () -> service.switchAsset(owner, 102L, SwitchAsset.DRIVER, new SwitchRequest(501L, stale)));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verify(repository, never()).removeDriverManual(anyLong(), anyLong());
        verify(repository, never()).createDriverManual(any(), anyLong());
    }

    @Test
    void ownerCanTransferChildVehicleWithoutChangingAssetOwnership() {
        authorize(owner, 102L, 10L);
        authorize(owner, 101L, 11L);
        when(repository.vehicleCompanyId(601L)).thenReturn(Optional.of(11L));
        var source = new SwitchBinding("VEHICLE", 41L, 101L, "111", 601L, 11L);
        when(repository.switchBindings(SwitchAsset.VEHICLE, 102L, 601L)).thenReturn(List.of(source));

        service.switchAsset(owner, 102L, SwitchAsset.VEHICLE, new SwitchRequest(601L, new SwitchPreview(null, List.of(source))));

        verify(repository).createVehicleDevice(new VehicleDeviceAssignmentRequest(10L, 601L, 102L, null), 7L);
        verify(repository).syncManualDriverVehicle(101L, null, 7L);
        verify(repository).syncManualDriverVehicle(102L, 601L, 7L);
    }

    @Test
    void rejectsAdminNonRootAndClientOutsideCompany() {
        var admin = new JwtUserContext(7L, 1L, "ADMIN", "admin@example.test", 1L);
        authorize(admin, 102L, 10L);
        when(repository.canAccessCompany(11L, 1L, "ADMIN")).thenReturn(true);
        when(repository.rootCompanyId()).thenReturn(Optional.of(1L));
        when(repository.vehicleCompanyId(601L)).thenReturn(Optional.of(11L));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.previewSwitch(admin, 102L, SwitchAsset.VEHICLE, 601L)).getStatusCode());

        var client = new JwtUserContext(8L, 10L, "CLIENTUSER", "client@example.test", 1L);
        authorize(client, 102L, 10L);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.previewSwitch(client, 102L, SwitchAsset.VEHICLE, 601L)).getStatusCode());
        verify(repository, never()).switchBindings(any(), anyLong(), anyLong());
    }

    private void authorize(JwtUserContext user, long deviceId, long companyId) {
        when(repository.deviceCompanyId(deviceId)).thenReturn(Optional.of(companyId));
        when(repository.canAccessCompany(companyId, user.companyId(), user.normalizedRole())).thenReturn(true);
    }
}
