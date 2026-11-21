import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { createRequire } from "node:module";
import { pathToFileURL } from "node:url";
import test from "node:test";
import ts from "typescript";
import React from "react";
import { renderToStaticMarkup } from "react-dom/server";

const require = createRequire(import.meta.url);
const utilitySource = await readFile(new URL("../src/features/telemetry/device/device-workspace/tabs/trip-route/utils/trip-journeys.ts", import.meta.url), "utf8");
const transpile = source => ts.transpileModule(source, { compilerOptions: { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2020, jsx: ts.JsxEmit.ReactJSX } }).outputText;
const dataUrl = source => `data:text/javascript;base64,${Buffer.from(source).toString("base64")}`;
const utilityUrl = dataUrl(transpile(utilitySource));
const { journeyCards, idleMetrics, journeyPlaybackPoints } = await import(utilityUrl);
const componentSource = await readFile(new URL("../src/features/telemetry/device/device-workspace/tabs/trip-route/components/trip-selection-list.tsx", import.meta.url), "utf8");
const componentJS = transpile(componentSource)
  .replaceAll('"../utils/trip-journeys"', JSON.stringify(utilityUrl))
  .replaceAll('"lucide-react"', JSON.stringify(pathToFileURL(require.resolve("lucide-react")).href))
  .replaceAll('"react/jsx-runtime"', JSON.stringify(pathToFileURL(require.resolve("react/jsx-runtime")).href));
const { TripSelectionList } = await import(dataUrl(componentJS));

function summary(id, type = "TRIP", overrides = {}) {
  return { id, type, status: "COMPLETED", startTime: "2026-11-10T01:00:00Z", endTime: "2026-11-10T01:04:00Z", durationSeconds: 240, distanceKm: 2,
    averageSpeed: 30, maximumSpeed: 50, driverName: "Test Driver", vehiclePlateNumber: "TEST", operationCost: 37000, fuelCost: 37000, roadCost: null, costCurrency: "IDR", fuelConsumption: 3.7, ...overrides };
}
const idles = [summary("IDLE-2", "IDLE", { durationSeconds: 60, fuelConsumption: 0.5, fuelCost: 5000 }), summary("IDLE-4", "IDLE", { durationSeconds: 45, fuelConsumption: 0.7, fuelCost: 7000 })];
const response = { trips: [summary("legacy-idle", "IDLE")], routes: [], journeys: [{ trip: summary("STOP-5", "STOP"), idleDetails: [] }, { trip: summary("TRIP-1"), idleDetails: idles }] };

test("only grouped journeys become top-level cards and legacy IDLE phases remain nested", () => {
  const cards = journeyCards(response);
  assert.deepEqual(cards.map(card => card.type), ["STOP", "TRIP"]);
  assert.equal(cards[1].idleDetails.length, 2);
  assert.equal(cards[1].fuelCost, 37000); // Idle costs are already inside this server-computed total.
  assert.deepEqual(idleMetrics(cards[1]), { count: 2, durationSeconds: 105, fuelConsumption: 1.2, fuelCost: 12000 });
});

test("missing idle measurements stay unavailable and genuine zero is preserved", () => {
  const card = { ...summary("TRIP-1"), idleDetails: [summary("IDLE-1", "IDLE", { fuelConsumption: 0, fuelCost: 0 })] };
  assert.equal(idleMetrics(card).fuelCost, 0);
  card.idleDetails.push(summary("IDLE-2", "IDLE", { fuelConsumption: null, fuelCost: null }));
  assert.equal(idleMetrics(card).fuelConsumption, null);
  assert.equal(idleMetrics(card).fuelCost, null);
  assert.deepEqual(journeyCards(undefined), []);
});

test("shared route boundary telemetry appears once in playback without removing route geometry", () => {
  const boundary = { telemetryId: 2, occurredAt: "2026-11-10T01:01:00Z" };
  const routes = [[{ telemetryId: 1 }, boundary], [boundary, { telemetryId: 3 }]];
  assert.deepEqual(journeyPlaybackPoints(routes).map(item => item.point.telemetryId), [1, 2, 3]);
  assert.equal(routes[1].length, 2);
});

test("actual trip selection card renders two card models plus per-idle duration, liters and money", () => {
  const html = renderToStaticMarkup(React.createElement(TripSelectionList, {
    trips: journeyCards(response), selectedId: "TRIP-1", checkedTripIds: new Set(["TRIP-1"]), allChecked: false, visible: true,
    onToggleAll() {}, onSelect() {}, onToggle() {}, onVisible() {},
  }));
  assert.equal((html.match(/<article/g) || []).length, 2);
  assert.equal((html.match(/role="listitem"/g) || []).length, 2);
  assert.match(html, /TRIP \/ IDLE/);
  assert.match(html, /IDLE 1/);
  assert.match(html, /IDLE 2/);
  assert.match(html, /45s/);
  assert.match(html, /0\.50 L/);
  assert.match(html, /0\.70 L/);
  assert.match(html, /5\.000/);
  assert.match(html, /7\.000/);
  assert.match(html, /37\.000/);
  assert.match(html, /Trip totals include the idle costs/);
});
