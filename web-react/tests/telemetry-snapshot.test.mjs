import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import ts from "typescript";
import { QueryClient, QueryObserver, replaceEqualDeep } from "@tanstack/react-query";

const source = await readFile(new URL("../src/features/telemetry/device/device-workspace/tabs/telemetry/utils/telemetry-snapshot.ts", import.meta.url), "utf8");
const { outputText } = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2020 } });
const { mergeTelemetrySnapshot: merge } = await import(`data:text/javascript;base64,${Buffer.from(outputText).toString("base64")}`);
const formattingSource = await readFile(new URL("../src/features/telemetry/device/device-workspace/tabs/telemetry/utils/telemetry-value.ts", import.meta.url), "utf8");
const unitsSource = await readFile(new URL("../src/features/telemetry/device/device-workspace/tabs/telemetry/utils/telemetry-units.ts", import.meta.url), "utf8");
const unitsOutput = ts.transpileModule(unitsSource, { compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2020 } }).outputText;
const unitsUrl = `data:text/javascript;base64,${Buffer.from(unitsOutput).toString("base64")}`;
const formattingOutput = ts.transpileModule(formattingSource, { compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2020 } }).outputText.replaceAll('"./telemetry-units"', JSON.stringify(unitsUrl));
const { formatTelemetryParameter } = await import(`data:text/javascript;base64,${Buffer.from(formattingOutput).toString("base64")}`);

const parameter = (fieldCode, numericValue, parameterId = "66") => ({ fieldCode, parameterId, label: fieldCode, numericValue });
function snapshot(overrides = {}) {
  return {
    device: { id: 4, imei: "receiver-a" }, driver: { paired: false }, vehicle: { paired: false },
    position: { latitude: -6, longitude: 107, speed: 45, satellites: 12, deviceTime: "2026-11-09T01:00:00Z" },
    connection: { signalStrength: 4, gnssStatus: "FIXED", tcpStatus: "CONNECTED", protocol: "ALELS_JSON" },
    packet: { id: 1, receivedAt: "2026-11-09T01:00:01Z" }, vehicleStatus: "TRIP",
    dataReceived: [parameter("voltage", 12.6), parameter("rpm", 1200, "36")],
    configuration: { instruments: [], bottomItems: [] }, parameterGroups: ["Permanent I/O"], track: [],
    ...overrides,
  };
}

test("548 and 10500 sparse packets retain independent general measurements and real packet metadata", () => {
  const previous = snapshot();
  for (const id of ["548", "10500"]) {
    const packet = { id: 2, receivedAt: "2026-11-09T01:00:05Z" };
    const current = snapshot({ dataReceived: [parameter(`io.${id}`, null, id)], position: { latitude: null, longitude: null, satellites: null }, connection: { signalStrength: null, gnssStatus: "NO FIX", tcpStatus: "DISCONNECTED" }, vehicleStatus: "UNKNOWN", packet });
    const result = merge(previous, current);
    assert.equal(result.dataReceived.find(p => p.fieldCode === "rpm").numericValue, 1200);
    assert.equal(result.position.latitude, -6);
    assert.equal(result.position.speed, 45);
    assert.equal(result.connection.signalStrength, 4);
    assert.equal(result.connection.gnssStatus, "FIXED");
    assert.equal(result.connection.tcpStatus, "DISCONNECTED");
    assert.equal(result.vehicleStatus, "TRIP");
    assert.deepEqual(result.packet, packet);
    assert.equal(previous.dataReceived.length, 2);
  }
});

test("missing placeholders do not erase a value, while zero, false and text changes update it", () => {
  let value = snapshot();
  for (const placeholder of [null, "", "-", "–", "—", "N/A", "waiting for data"]) {
    value = merge(value, snapshot({ dataReceived: [{ ...parameter("voltage", null), value: placeholder }] }));
    assert.equal(value.dataReceived.find(p => p.fieldCode === "voltage").numericValue, 12.6);
  }
  value = merge(value, snapshot({ dataReceived: [parameter("voltage", 0), { fieldCode: "ignition", parameterId: "239", booleanValue: false }] }));
  assert.equal(value.dataReceived.find(p => p.fieldCode === "voltage").numericValue, 0);
  assert.equal(value.dataReceived.find(p => p.fieldCode === "ignition").booleanValue, false);
  value = merge(value, snapshot({ dataReceived: [{ fieldCode: "mode", value: "OFF" }] }));
  assert.equal(value.dataReceived.find(p => p.fieldCode === "mode").value, "OFF");
});

test("each normalized field sharing an IO ID retains its own measurement", () => {
  const previous = snapshot({ dataReceived: [parameter("pitch", 3, "548"), parameter("roll", -2, "548")] });
  const result = merge(previous, snapshot({ dataReceived: [parameter("pitch", 0, "548"), parameter("roll", null, "548")] }));
  assert.deepEqual(result.dataReceived.map(p => p.numericValue), [0, -2]);
});

test("new GPS zero values and an actual no-fix measurement replace prior values", () => {
  const result = merge(snapshot(), snapshot({ position: { speed: 0, angle: 0, altitude: 0, satellites: 0, latitude: null, longitude: null }, connection: { signalStrength: 0, gnssStatus: "NO FIX", tcpStatus: "CONNECTED" }, vehicleStatus: "STOP" }));
  assert.equal(result.position.speed, 0);
  assert.equal(result.position.altitude, 0);
  assert.equal(result.position.satellites, 0);
  assert.equal(result.connection.signalStrength, 0);
  assert.equal(result.connection.gnssStatus, "NO FIX");
  assert.equal(result.vehicleStatus, "STOP");
});

test("another receiver never inherits measurements even when either identifier matches", () => {
  for (const device of [{ id: 5, imei: "receiver-a" }, { id: 4, imei: "receiver-b" }]) {
    const current = snapshot({ device, dataReceived: [], position: {} });
    assert.strictEqual(merge(snapshot(), current), current);
    assert.deepEqual(merge(snapshot(), current).dataReceived, []);
  }
});

test("a cold cache preserves genuine absence instead of inventing measurements", () => {
  const current = snapshot({ dataReceived: [], position: {} });
  assert.strictEqual(merge(undefined, current), current);
});

test("instrument zero survives missing packets, then updates to a new valid value even while offline", () => {
  let previous = snapshot({ instrumentData: [parameter("rpm", 500, "88")] });
  previous = merge(previous, snapshot({ instrumentData: [parameter("rpm", 0, "88")] }));
  assert.equal(previous.instrumentData[0].numericValue, 0);
  for (const missing of [[], [{ ...parameter("rpm", null, "88"), value: "-" }]]) {
    previous = merge(previous, snapshot({ device: { id: 4, imei: "receiver-a", online: false }, instrumentData: missing }));
    assert.equal(previous.instrumentData[0].numericValue, 0);
  }
  previous = merge(previous, snapshot({ instrumentData: [parameter("rpm", 750, "88")] }));
  assert.equal(previous.instrumentData[0].numericValue, 750);
});

test("cold API instrument history, OFF and invalid measurements remain source-scoped", () => {
  const restored = snapshot({ dataReceived: [], instrumentData: [parameter("voltage", 0), { fieldCode: "ignition", parameterId: "239", booleanValue: false }] });
  const cold = merge(undefined, restored);
  assert.equal(cold.instrumentData[0].numericValue, 0);
  assert.equal(cold.instrumentData[1].booleanValue, false);
  const invalid = merge(cold, snapshot({ instrumentData: [{ ...parameter("voltage", Number.NaN), value: "NaN" }] }));
  assert.equal(invalid.instrumentData[0].numericValue, 0);
  const other = merge(cold, snapshot({ device: { id: 5, imei: "receiver-b" }, instrumentData: [] }));
  assert.deepEqual(other.instrumentData, []);
});

test("the shared instrument and received-data formatter displays zero conversions and OFF", () => {
  assert.equal(formatTelemetryParameter({ fieldCode: "temperature", label: "Temperature", numericValue: 32, unit: "°F" }, "°C"), "0 °C");
  assert.equal(formatTelemetryParameter({ fieldCode: "ignition", label: "Ignition", booleanValue: false }), "OFF");
});

test("query cache keeps measurements across tab observer unmount/remount and isolates devices", async () => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const options = { queryKey: ["device-workspace", "telemetry", 4], queryFn: async () => snapshot(), structuralSharing: (old, next) => replaceEqualDeep(old, merge(old, next)) };
  const telemetry = new QueryObserver(client, options);
  await telemetry.refetch();
  telemetry.destroy();
  const received = new QueryObserver(client, { ...options, queryFn: async () => snapshot({ dataReceived: [parameter("io.548", null, "548")] }) });
  await received.refetch();
  received.destroy();
  const remounted = new QueryObserver(client, options);
  assert.equal(remounted.getCurrentResult().data.dataReceived.find(p => p.fieldCode === "rpm").numericValue, 1200);
  assert.equal(client.getQueryData(["device-workspace", "telemetry", 5]), undefined);
  remounted.destroy();
  client.clear();
});
