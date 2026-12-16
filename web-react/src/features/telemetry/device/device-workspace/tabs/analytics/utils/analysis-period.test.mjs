import assert from "node:assert/strict";
import { test } from "node:test";
import { localFields, parseLocalTime } from "./analysis-period.ts";

test("Jakarta second precision survives conversion to UTC and back", () => {
  const start = parseLocalTime("09/12/2026", "10:42:15", 420);
  const end = parseLocalTime("09/12/2026", "10:42:50", 420);
  assert.equal(new Date(start).toISOString(), "2026-12-09T03:42:15.000Z");
  assert.equal(end - start, 35_000);
  assert.deepEqual(localFields(end, 420), { date: "09/12/2026", time: "10:42:50" });
});

test("midnight crossing keeps exact seconds and impossible dates are rejected", () => {
  assert.equal(parseLocalTime("01/01/2027", "00:00:03", 420) -
    parseLocalTime("31/12/2026", "23:59:58", 420), 5_000);
  assert.ok(Number.isNaN(parseLocalTime("29/02/2026", "00:00:00", 0)));
  assert.ok(Number.isNaN(parseLocalTime("01/01/2027", "24:00:00", 0)));
});
