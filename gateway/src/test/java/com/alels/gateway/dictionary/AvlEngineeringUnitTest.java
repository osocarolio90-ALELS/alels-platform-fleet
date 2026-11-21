package com.alels.gateway.dictionary;

import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AvlEngineeringUnitTest {
    @Test
    void batteryCurrentIsDecodedInTheDocumentedUnitBeforeAnyDisplayConversion() {
        var fmc650=DeviceDictionaryLoader.load("fmc650").find("68");
        assertEquals("mA",fmc650.getUnit());
        assertEquals(51,AvlValueConverter.scale(51,fmc650.getMultiplier(),0));
        for(String code:new String[]{"fmc003","fmb003","fmc125","fmb125","fmc150","fmb150"}) {
            var definition=DeviceDictionaryLoader.load(code).find("68");
            assertEquals("A",definition.getUnit());
            assertEquals(.051,AvlValueConverter.scale(51,definition.getMultiplier(),0),1e-12);
        }
        assertEquals("0.051",AvlValueConverter.formatEngineering(.051));
    }

    @Test
    void allShippedResourcesHaveValidNumericContractsAndPairedResourcesMatch() {
        for(String code:new String[]{"fmc650","alels_hubio","fmc003","fmb003","fmc125","fmb125","fmc150","fmb150"}) {
            var dictionary=DeviceDictionaryLoader.load(code);
            assertEquals(dictionary.getTotal_avl(),dictionary.getAvl().size());
            dictionary.getAvl().forEach((id,definition)->{
                assertTrue(Double.isFinite(definition.getMultiplier()),code+"/"+id);
                assertNotNull(definition.getUnit());
            });
        }
        for(String series:new String[]{"003","125","150"}) {
            var fmc=DeviceDictionaryLoader.load("fmc"+series).getAvl();
            var fmb=DeviceDictionaryLoader.load("fmb"+series).getAvl();
            assertEquals(fmc.keySet(),fmb.keySet());
            fmc.forEach((id,d)->{assertEquals(d.getUnit(),fmb.get(id).getUnit());assertEquals(d.getMultiplier(),fmb.get(id).getMultiplier());});
        }
    }

    @Test
    void temperatureFootnotesSignedValuesVoltageAndHighVoltageScalingRemainExact() {
        for(String code:new String[]{"fmc003","fmc125","fmc150"}) {
            var temperature=DeviceDictionaryLoader.load(code).find("25");
            assertEquals(-1.23,AvlValueConverter.scale(AvlValueConverter.numericValue(65413,temperature),temperature.getMultiplier(),0),1e-12);
            assertEquals(.1,DeviceDictionaryLoader.load(code).find("86").getMultiplier());
        }
        assertEquals(12.292,AvlValueConverter.scale(12292,.001,0));
        var highVoltage=DeviceDictionaryLoader.load("fmc650").find("10879");
        assertEquals("mV",highVoltage.getUnit());assertEquals(5000,AvlValueConverter.scale(100,highVoltage.getMultiplier(),0));
        assertEquals("0.051 A",AvlValueConverter.convert(Map.of("68",51),"fmc125").get("Battery Current (68)"));
    }
}
