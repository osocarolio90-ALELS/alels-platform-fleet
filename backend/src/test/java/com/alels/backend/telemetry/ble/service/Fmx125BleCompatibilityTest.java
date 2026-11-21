package com.alels.backend.telemetry.ble.service;

import com.alels.backend.telemetry.ble.dto.EyeBeaconDtos.ReceivedPacket;
import com.alels.backend.telemetry.ble.repository.BleObservationRepository;
import com.alels.backend.telemetry.device.repository.TelemetryDeviceRepository;
import com.alels.backend.telemetry.device.repository.TelemetryDeviceRepository.DeviceAccess;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class Fmx125BleCompatibilityTest {
    private final BleObservationService service = new BleObservationService(
            mock(BleObservationRepository.class), mock(TelemetryDeviceRepository.class), 300);
    private static final String SIMPLE = "1101000000000000000000007CD9F408DA2CD3";
    private static final String ADVANCED = "010E0001D401067CD9F408DA2C02016D160001CF01067CD9F4134EE102090C454F12B700FFFF6F160001C501062A57812B005502090C464808A401FFFE67";

    private ReceivedPacket packet(String model, String protocol, String io) {
        return new ReceivedPacket(125, Instant.parse("2026-11-10T01:00:00Z"), Instant.parse("2026-11-10T00:59:59Z"),
                protocol,"WIFI",io,-6.2,107.0,30,0.8,12,model);
    }

    @Test
    void simple385ProducesCardsFor125AndNeverBecomesBeaconOn650() {
        for(String model:List.of("FMB125","FMC125")) {
            var page=service.parseReceivedPackets(new DeviceAccess(1L,"125000000000001",1L),
                    List.of(packet(model,"ALELS_JSON","{\"385\":\""+SIMPLE+"\"}")),1);
            assertEquals(1,page.beacons().size()); assertTrue(page.errors().isEmpty());
            var card=page.beacons().getFirst();
            assertEquals(385,card.source().ioId()); assertEquals(-45,card.measurement().rssiDbm());
            assertEquals("125000000000001",card.source().receiverImei());
            assertEquals(-6.2,card.source().receiverGps().latitude());
        }
        var page=service.parseReceivedPackets(new DeviceAccess(2L,"650000000000001",1L),
                List.of(packet("FMC650","ALELS_JSON","{\"385\":\""+SIMPLE+"\"}")),1);
        assertTrue(page.beacons().isEmpty());
    }

    @Test
    void advanced548RetainsAllBlocksAndConditionalSensorValuesAcrossTransports() {
        service.configureCaptureMetadata("", "125000000000001/*=EYE_BEACON_BATTERY_V1|EYE_SENSOR_SHORT_V1", "");
        for(String model:List.of("FMC125","FMB125","FMC650")) {
            var json=service.parseReceivedPackets(new DeviceAccess(1L,"125000000000001",1L),
                    List.of(packet(model,"ALELS_JSON","{\"548\":\""+ADVANCED+"\"}")),1);
            var codec=service.parseReceivedPackets(new DeviceAccess(1L,"125000000000001",1L),
                    List.of(packet(model,"TELTONIKA_CODEC8E","{\"548\":\""+ADVANCED+"\"}")),1);
            assertEquals(3,json.beacons().size());
            assertEquals(json.errors(),codec.errors());
            for(int i=0;i<3;i++) {
                assertEquals(json.beacons().get(i).identity(),codec.beacons().get(i).identity());
                assertEquals(json.beacons().get(i).measurement(),codec.beacons().get(i).measurement());
                assertEquals(548,json.beacons().get(i).source().ioId());
            }
            var eyeSensor=json.beacons().get(1).measurement();
            assertNotNull(eyeSensor.sensorData());
            assertEquals(31.41,eyeSensor.sensorData().temperatureCelsius(),0.00001);
            assertEquals(3110,eyeSensor.batteryMillivolts());
        }
    }

    @Test
    void unconfiguredReceiverKeepsAdditionalDataWithoutInventingCapturedMeasurements() {
        var page=service.parseReceivedPackets(new DeviceAccess(1L,"125000000000001",1L),
                List.of(packet("FMC125","ALELS_JSON","{\"548\":\""+ADVANCED+"\"}")),1);
        assertEquals(3,page.beacons().size());
        assertNull(page.beacons().get(1).measurement().sensorData());
        assertEquals("0C454F12B700FFFF6F",page.beacons().get(1).measurement().otherParameters().get(2));
    }
}
