import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import ts from "typescript";

async function load(relative) {
  const source = await readFile(new URL(relative, import.meta.url), "utf8");
  const result = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2020 } });
  return import(`data:text/javascript;base64,${Buffer.from(result.outputText).toString("base64")}`);
}
const { vehicleMapPosition } = await load("../src/features/telemetry/device/device-workspace/tabs/telemetry/utils/vehicle-map-position.ts");
const { vehicleMarkerSvg } = await load("../src/features/telemetry/device/device-workspace/tabs/telemetry/components/vehicle-map-marker.ts");
const point = { latitude: -6, longitude: 107, angle: 45, occurredAt: "2026-11-10T01:00:00Z" };

test("missing or invalid latest GPS keeps the complete last real GPS pair and heading", () => {
  for (const position of [{}, { latitude: 0, longitude: 0 }, { latitude: null, longitude: null }, { latitude: -7, longitude: null }]) {
    const result = vehicleMapPosition(position, [point]);
    assert.equal(result.latitude, -6);
    assert.equal(result.longitude, 107);
    assert.equal(result.angle, 45);
    assert.equal(result.historical, true);
  }
});

test("newest valid point wins, invalid points do not erase it, and current GPS is recognized", () => {
  const next = { ...point, latitude: -7, angle: 90, occurredAt: "2026-11-10T01:01:00Z" };
  assert.equal(vehicleMapPosition({}, [point, next, { ...next, latitude: 0, longitude: 0 }]).latitude, -7);
  assert.equal(vehicleMapPosition({ ...next, deviceTime: next.occurredAt }, [point, next]).historical, false);
  assert.equal(vehicleMapPosition({ latitude: -8, longitude: 108 }, []).latitude, -8);
});

test("no GPS history never creates a vehicle marker at a default or another device's position", () => {
  assert.equal(vehicleMapPosition({}, []), undefined);
  assert.equal(vehicleMapPosition({ latitude: 0, longitude: 0 }, []), undefined);
  assert.equal(vehicleMapPosition({ latitude: Number.NaN, longitude: 107 }, []), undefined);
  assert.equal(vehicleMapPosition({ latitude: 0, longitude: 107 }, []).latitude, 0);
});

test("car, motorcycle and truck types retain their existing distinct icons", () => {
  assert.notEqual(vehicleMarkerSvg("Car"), vehicleMarkerSvg("Motorcycle"));
  assert.notEqual(vehicleMarkerSvg("Truck"), vehicleMarkerSvg("Motorcycle"));
  assert.equal(vehicleMarkerSvg("motor cycle"), vehicleMarkerSvg("Motorcycle"));
});
