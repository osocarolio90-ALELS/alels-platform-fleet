package com.alels.backend.assetregister.service;

import com.alels.backend.assetregister.dto.AssetMoveDtos.AssetMoveRecord;
import com.alels.backend.assetregister.dto.AssetMoveDtos.AssetMoveRequest;
import com.alels.backend.assetregister.repository.AssetMoveRepository;
import com.alels.backend.serverops.shared.security.JwtUserContext;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AssetMoveServiceTest {
    private final AssetMoveRepository repository=mock(AssetMoveRepository.class);
    private final AssetMoveService service=new AssetMoveService(repository);
    private final JwtUserContext root=new JwtUserContext(1L,1L,"SUPERADMIN","test@example.invalid",0);

    private AssetMoveRequest request(String type,List<Long> ids) {
        return new AssetMoveRequest(type,ids,22L);
    }

    @Test
    void activeDependenciesBlockAllThreeAssetTypesWithoutChangingOwnership() {
        for(String type:List.of("DEVICE","VEHICLE","DRIVER")) {
            reset(repository);
            when(repository.findAssets(type,List.of(3L))).thenReturn(List.of(new AssetMoveRecord(3L,21L,"ASSET")));
            when(repository.canAccessCompany(anyLong(),eq(1L),eq("SUPERADMIN"))).thenReturn(true);
            when(repository.dependencies(type,3L)).thenReturn(List.of("Telemetry Group BBBBB (active)"));
            var error=assertThrows(ResponseStatusException.class,()->service.move(root,request(type,List.of(3L))));
            assertEquals(409,error.getStatusCode().value());
            assertTrue(error.getReason().contains("BBBBB"));
            verify(repository,never()).move(anyString(),anyLong(),anyLong(),anyLong());
            verify(repository,never()).logMove(anyLong(),anyLong(),anyString(),anyLong(),anyLong(),anyLong());
        }
    }

    @Test
    void dependencyFreeAssetsCanMoveWithAnAuditRecord() {
        for(String type:List.of("DEVICE","VEHICLE","DRIVER")) {
            reset(repository);
            when(repository.findAssets(type,List.of(3L))).thenReturn(List.of(new AssetMoveRecord(3L,21L,"ASSET")));
            when(repository.canAccessCompany(anyLong(),eq(1L),eq("SUPERADMIN"))).thenReturn(true);
            when(repository.dependencies(type,3L)).thenReturn(List.of());
            assertEquals(1,service.move(root,request(type,List.of(3L))));
            verify(repository).move(type,3L,22L,1L);
            verify(repository).logMove(1L,1L,type,3L,21L,22L);
        }
    }

    @Test
    void dependencyOnOneSelectedAssetPreventsAnyBulkOwnershipUpdate() {
        when(repository.findAssets("DEVICE",List.of(3L,4L))).thenReturn(List.of(
                new AssetMoveRecord(3L,21L,"FIRST"),new AssetMoveRecord(4L,21L,"SECOND")));
        when(repository.canAccessCompany(anyLong(),eq(1L),eq("SUPERADMIN"))).thenReturn(true);
        when(repository.dependencies("DEVICE",3L)).thenReturn(List.of());
        when(repository.dependencies("DEVICE",4L)).thenReturn(List.of("Assignment vehicle TEST"));
        assertThrows(ResponseStatusException.class,()->service.move(root,request("DEVICE",List.of(3L,4L))));
        verify(repository,never()).move(anyString(),anyLong(),anyLong(),anyLong());
    }

    @Test
    void inaccessibleTargetCompanyPreventsTheMove() {
        when(repository.findAssets("DEVICE",List.of(3L))).thenReturn(List.of(new AssetMoveRecord(3L,21L,"ASSET")));
        when(repository.canAccessCompany(21L,1L,"SUPERADMIN")).thenReturn(true);
        when(repository.canAccessCompany(22L,1L,"SUPERADMIN")).thenReturn(false);
        var error=assertThrows(ResponseStatusException.class,()->service.move(root,request("DEVICE",List.of(3L))));
        assertEquals(403,error.getStatusCode().value());
        verify(repository,never()).move(anyString(),anyLong(),anyLong(),anyLong());
    }
}
