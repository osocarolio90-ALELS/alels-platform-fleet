import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import ts from "typescript";
const data=source=>`data:text/javascript;base64,${Buffer.from(source).toString("base64")}`;
const compile=source=>ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2020}}).outputText;
const base="../src/features/telemetry/device/device-workspace/tabs/telemetry/utils/";
const unitUrl=data(compile(await readFile(new URL(base+"telemetry-units.ts",import.meta.url),"utf8")));
const {convertTelemetryNumeric:convert,compatibleTelemetryUnits:units}=await import(unitUrl);
const formatting=compile(await readFile(new URL(base+"telemetry-value.ts",import.meta.url),"utf8")).replaceAll('"./telemetry-units"',JSON.stringify(unitUrl));
const {formatTelemetryParameter:format}=await import(data(formatting));

test("FMC650 original 51 mA stays 51 mA, converts once to 0.051 A, and matches decoded FMX125 current",()=>{
 assert.equal(format({numericValue:51,unit:"mA"}),"51 mA");
 assert.equal(format({numericValue:51,unit:"mA"},"A"),"0.051 A");
 assert.equal(format({numericValue:.051,unit:"A"},"A"),"0.051 A");
 assert.equal(format({numericValue:.051,unit:"A"},"mA"),"51 mA");
 assert.deepEqual(units("mA"),["mA","A","µA"]);
});

test("voltage, distance, speed, volume, time, pressure and energy conversions are dimension-scoped",()=>{
 for(const [value,from,to,expected] of [[12292,"mV","V",12.292],[51,"A","mA",51000],[2500,"m","km",2.5],[36,"km/h","m/s",10],[1500,"ml","l",1.5],[3600,"s","h",1],[100,"kPa","bar",1],[1000,"Wh","kWh",1]])
  assert.ok(Math.abs(convert(value,from,to)-expected)<1e-10,`${from}->${to}`);
 assert.equal(convert(0,"mA","A"),0);
 assert.ok(Math.abs(convert(-40,"°C","°F")+40)<1e-10);
});

test("invalid or dimensionally incompatible conversions never relabel the original number",()=>{
 assert.equal(convert(51,"mA","V"),null);
 assert.equal(convert(50,"%","l"),null);
 assert.equal(convert(51,null,"A"),null);
 assert.equal(convert(NaN,"mA","A"),null);
 assert.equal(format({numericValue:51,unit:"mA"},"V"),"—");
 assert.equal(format({numericValue:1,unit:"custom"}),"1 custom");
});

test("SI prefix case is preserved and unsupported uppercase prefixes are not guessed",()=>{
 assert.equal(convert(1,"mW","W"),.001);
 assert.equal(convert(1,"MW","W"),1000000);
 assert.equal(convert(1,"mW","MW"),1e-9);
 assert.equal(convert(1,"MV","V"),null);
 assert.equal(convert(1,"mV","V"),.001);
});
