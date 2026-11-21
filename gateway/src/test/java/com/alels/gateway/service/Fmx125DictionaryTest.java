package com.alels.gateway.service;

import com.alels.gateway.dictionary.DeviceDictionaryLoader;
import com.alels.gateway.dictionary.AvlValueConverter;
import com.alels.gateway.model.DeviceModelInfo;
import com.alels.gateway.normalizer.AlelsJsonTelemetryNormalizer;
import com.alels.gateway.normalizer.EyeBeaconTelemetryNormalizer;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class Fmx125DictionaryTest {
    @Test
    void realCodec8EVariableIoMatchesAlelsJsonBleObservations() throws Exception {
        String hex="010E0001D401067CD9F408DA2C02016D160001CF01067CD9F4134EE102090C454F12B700FFFF6F160001C501062A57812B005502090C464808A401FFFE67";
        byte[] value=java.util.HexFormat.of().parseHex(hex);
        var bodyBytes=new java.io.ByteArrayOutputStream();
        var body=new java.io.DataOutputStream(bodyBytes);
        body.writeByte(0x8e);body.writeByte(1);body.writeLong(1793667600000L);body.writeByte(0);
        body.writeInt(1070000000);body.writeInt(-62000000);body.writeShort(30);body.writeShort(0);body.writeByte(12);body.writeShort(0);
        body.writeShort(548);body.writeShort(1);
        for(int i=0;i<4;i++)body.writeShort(0);
        body.writeShort(1);body.writeShort(548);body.writeShort(value.length);body.write(value);body.writeByte(1);
        byte[] bytes=bodyBytes.toByteArray();
        var frameBytes=new java.io.ByteArrayOutputStream();var frame=new java.io.DataOutputStream(frameBytes);
        frame.writeInt(0);frame.writeInt(bytes.length);frame.write(bytes);
        frame.writeInt(com.alels.gateway.util.TeltonikaCrc16.calculate(bytes,0,bytes.length));
        var parsed=new com.alels.gateway.parser.TeltonikaCodec8EParser().parse(frameBytes.toByteArray());
        assertTrue(parsed.isValid());
        var codec=parsed.getTelemetryList().getFirst();
        var json=AlelsJsonTelemetryNormalizer.normalize(("{\"T\":\"data\",\"A\":\"125000000000001\",\"548\":\""+hex+"\"}").getBytes(StandardCharsets.UTF_8));
        EyeBeaconTelemetryNormalizer.normalize(codec);EyeBeaconTelemetryNormalizer.normalize(json);
        assertEquals(codec.getEyeBeacons(),json.getEyeBeacons());
    }
    @Test
    void signedCodecValuesAndSignedJsonValuesProduceTheSameMeasurements() {
        var temperature=DeviceDictionaryLoader.load("fmc125").find("25");
        assertEquals(-123.0,AvlValueConverter.numericValue(65413,temperature));
        assertEquals(-123.0,AvlValueConverter.numericValue(-123,temperature));
        assertNull(AvlValueConverter.numericValue("010203",DeviceDictionaryLoader.load("fmc125").find("385")));
    }
    @Test
    void changingTheRegisteredModelInvalidatesTheOldNormalizationContract() {
        var model=new DeviceModelInfo();model.setDictionaryCode("FMC650");
        assertFalse(DeviceModelResolver.matchesRegisteredDictionary(model,"FMC125"));
        assertFalse(DeviceModelResolver.matchesRegisteredDictionary(model,"FMB125"));
        assertTrue(DeviceModelResolver.matchesRegisteredDictionary(model,"fmc650"));
        assertTrue(DeviceModelResolver.matchesRegisteredDictionary(model,null));
    }
    @Test
    void bothResourcesLoadThroughTheExistingImporterAndKeepThe125Contract() {
        for (String code : new String[]{"fmc125", "fmb125"}) {
            var dictionary = DeviceDictionaryLoader.load(code);
            assertEquals(640, dictionary.getTotal_avl());
            assertEquals(640, DictionaryParser.parse(code + ".json").size());
            assertEquals("Data Mode", dictionary.find("80").getName());
            assertEquals("Total Mileage", dictionary.find("87").getName());
            assertEquals("Beacon", dictionary.find("385").getName());
            assertEquals("Signed", dictionary.find("72").getType());
            assertEquals("2", dictionary.find("66").getBytes());
            assertEquals(12.292, dictionary.find("66").getMultiplier()*12292, 0.000001);
            assertEquals(31.82, dictionary.find("25").getMultiplier()*3182, 0.000001);
            var model = new DeviceModelInfo();
            model.setBrandCode("TELTONIKA"); model.setModelCode(code.toUpperCase());
            model.setParserCode("ALELS_JSON"); model.setDictionaryCode(code);
            assertFalse(DictionaryRegistryResolver.usesAlelsHubFmc650Contract(model));
            assertEquals(code, DictionaryRegistryResolver.resolveDictionaryCode(model));
        }
        assertNotEquals("Beacon", DeviceDictionaryLoader.load("fmc650").find("385").getName());
    }

    @Test
    void alelsJsonKeepsRawIoForTheSelectedDeviceAndUsesExistingBleParser() throws Exception {
        String simple="1101000000000000000000007CD9F408DA2CD3";
        String advanced="010E0001D401067CD9F408DA2C02016D160001CF01067CD9F4134EE102090C454F12B700FFFF6F160001C501062A57812B005502090C464808A401FFFE67";
        String json="{\"T\":\"data\",\"A\":\"125000000000001\",\"80\":3,\"87\":123456,\"385\":\""+simple+"\",\"548\":\""+advanced+"\"}";
        var data=AlelsJsonTelemetryNormalizer.normalize(json.getBytes(StandardCharsets.UTF_8));
        assertEquals(3, ((Number)data.getIoData().get("80")).intValue());
        assertEquals(123456, ((Number)data.getIoData().get("87")).intValue());
        EyeBeaconTelemetryNormalizer.normalize(data);
        assertEquals(2,data.getEyeBeacons().size());
        assertEquals(1,data.getEyeBeacons().getFirst().beacons().size());
        assertEquals(-45,data.getEyeBeacons().getFirst().beacons().getFirst().rssiDbm());
        assertEquals(3,data.getEyeBeacons().getLast().beacons().size());
    }
}
