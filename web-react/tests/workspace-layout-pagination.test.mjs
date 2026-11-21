import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import ts from "typescript";

async function loadUtility(relativePath) {
  const source = await readFile(new URL(relativePath, import.meta.url), "utf8");
  const { outputText } = ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2020 } });
  return import(`data:text/javascript;base64,${Buffer.from(outputText).toString("base64")}`);
}
const { completeBottomInstruments, resolveBottomInstrument, selectBottomInstrumentSource } = await loadUtility("../src/features/telemetry/device/device-workspace/tabs/telemetry/utils/bottom-instruments.ts");
const { bleTablePage, receivedBleRows } = await loadUtility("../src/features/telemetry/device/device-workspace/tabs/data-received/utils/ble-table-pagination.ts");
const card = (telemetryId, blockIndex, ioId = 548) => ({ source: { telemetryId, blockIndex, ioId } });

test("bottom card source changes replace the saved name, IO, unit and stale fallback together", () => {
  const old = { slot: "FUEL", label: "Fuel Level", primaryFieldCode: "fuel_level", primaryParameterId: "87", unit: "%", fallbackFieldCode: "fuel", fallbackParameterId: "89" };
  const selected = selectBottomInstrumentSource(old, { fieldCode: "external_voltage", label: "External Voltage", sourceIoId: "66", unit: "V" });
  assert.equal(selected.label, "External Voltage");
  assert.equal(selected.primaryParameterId, "66");
  assert.equal(selected.unit, "V");
  assert.equal(selected.fallbackFieldCode, null);
  assert.equal(selected.fallbackParameterId, null);
  assert.equal(old.label, "Fuel Level");
  const source = { fieldCode: "external_voltage", parameterId: "66", label: "External Voltage", numericValue: 12.2, unit: "V" };
  assert.strictEqual(resolveBottomInstrument([source], selected), source);
});

test("bottom cards resolve the exact field and IO pair, never a same-name different-IO source or fallback", () => {
  const selected = { slot: "SPEED", primaryFieldCode: "vehicle_speed", primaryParameterId: "80", fallbackFieldCode: "gps.speed" };
  const other = { fieldCode: "vehicle_speed", parameterId: "24", label: "Vehicle Speed", numericValue: 50 };
  const fallback = { fieldCode: "gps.speed", label: "GNSS Speed", numericValue: 10 };
  const exact = { fieldCode: "vehicle_speed", parameterId: "80", label: "Vehicle Speed", numericValue: 0 };
  assert.strictEqual(resolveBottomInstrument([other, fallback, exact], selected), exact);
  assert.equal(resolveBottomInstrument([other, fallback], selected), undefined);
  assert.equal(resolveBottomInstrument([{ ...exact, fieldCode: "another_field" }], selected), undefined);
});

test("core sources and unconfigured bottom cards cannot inherit IO variants or old values", () => {
  const core = { slot: "SPEED", primaryFieldCode: "gps.speed" };
  assert.equal(resolveBottomInstrument([{ fieldCode: "gps.speed", parameterId: "24", numericValue: 10 }], core), undefined);
  const cleared = selectBottomInstrumentSource({ slot: "BOTTOM_01", primaryFieldCode: "voltage", primaryParameterId: "66" });
  assert.equal(resolveBottomInstrument([{ fieldCode: "voltage", parameterId: "66", numericValue: 12 }], cleared), undefined);
  const state = { fieldCode: "ignition", parameterId: "239", label: "Ignition", booleanValue: false };
  assert.strictEqual(resolveBottomInstrument([state], { slot: "IGNITION", primaryFieldCode: "ignition", primaryParameterId: "239" }), state);
});

test("seven saved instrument mappings remain intact and seven unconfigured slots are exposed", () => {
  const original = Array.from({ length: 7 }, (_, i) => ({ slot: `SAVED_${i}`, primaryParameterId: String(60 + i), unit: "V" }));
  const result = completeBottomInstruments(original);
  assert.equal(result.length, 14);
  assert.deepEqual(result.slice(0, 7), original);
  assert.equal(original.length, 7);
  assert.ok(result.slice(7).every(item => !item.primaryFieldCode && !item.primaryParameterId));
  assert.equal(new Set(result.map(item => item.slot)).size, 14);
});

test("fourteen custom mappings survive reload unchanged and generated slots avoid collisions", () => {
  const custom = Array.from({ length: 14 }, (_, i) => ({ slot: `BOTTOM_${String(i + 1).padStart(2, "0")}`, primaryFieldCode: `field.${i}` }));
  assert.deepEqual(completeBottomInstruments(custom), custom);
  assert.deepEqual(completeBottomInstruments([...custom, { slot: "EXCESS" }]), custom);
  const padded = completeBottomInstruments([custom[0], custom[2]]);
  assert.equal(new Set(padded.map(item => item.slot)).size, 14);
  assert.equal(completeBottomInstruments([]).length, 14);
});

test("BLE pagination bounds a single large multi-beacon packet without dropping independent blocks", () => {
  const rows = receivedBleRows([{ beacons: Array.from({ length: 257 }, (_, i) => card(10, i)) }]);
  const seen = [];
  for (let page = 0; page < 18; page++) {
    const result = bleTablePage(rows, page, 15);
    assert.ok(result.rows.length <= 15);
    assert.equal(result.totalPages, 18);
    seen.push(...result.rows);
  }
  assert.equal(new Set(seen.map(item => item.source.blockIndex)).size, 257);
  assert.equal(bleTablePage(rows, 17, 15).rows.length, 2);
});

test("cursor page overlaps are deduplicated by source block, while 10500 rows remain independent", () => {
  const rows = receivedBleRows([{ beacons: [card(10, 0), card(10, 1), card(10, 0, 10500)] }, { beacons: [card(10, 1), card(9, 0), card(8, 0, 385)] }]);
  assert.equal(rows.length, 4);
  assert.deepEqual(rows.map(row => row.source.telemetryId), [10, 10, 10, 9]);
});

test("all offered row sizes, last-page bounds, empty history and shrinking history are handled", () => {
  const rows = Array.from({ length: 201 }, (_, i) => card(201 - i, 0));
  for (const size of [15, 25, 50, 75, 100]) {
    assert.equal(bleTablePage(rows, 0, size).rows.length, size);
    const last = bleTablePage(rows, 1000, size);
    assert.equal(last.page, last.totalPages - 1);
    assert.ok(last.rows.length > 0 && last.rows.length <= size);
  }
  assert.deepEqual(bleTablePage([], 10, 15), { page: 0, totalPages: 0, rows: [] });
  assert.equal(bleTablePage(rows.slice(0, 2), 10, 15).page, 0);
  assert.equal(bleTablePage(rows, -10, 15).page, 0);
  assert.equal(bleTablePage(rows, 0, 0).rows.length, 15);
});
