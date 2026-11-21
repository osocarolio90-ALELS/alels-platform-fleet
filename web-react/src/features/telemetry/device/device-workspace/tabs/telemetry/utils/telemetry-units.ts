/** Factors express one unit in its dimension's base unit. AVL multipliers are applied by the server first. */
const dimensions = [
  { units: { m: 1, km: 1000, mi: 1609.344 }, aliases: { meter: "m", meters: "m", mile: "mi", miles: "mi" } },
  { units: { "km/h": 1, mph: 1.609344, "m/s": 3.6 }, aliases: { kph: "km/h" } },
  { units: { l: 1, ml: .001, gal: 3.785411784, "m³": 1000 }, aliases: { liter: "l", litre: "l", liters: "l", litres: "l", gallon: "gal", m3: "m³" } },
  { units: { "l/h": 1, "ml/h": .001, "l/min": 60, "ml/min": .06, "gal/h": 3.785411784 }, aliases: {} },
  { units: { "°C": 1, "°F": 1, K: 1 }, aliases: { c: "°C", f: "°F", k: "K" } },
  { units: { mA: .001, A: 1, "µA": .000001 }, aliases: { ma: "mA", a: "A", ua: "µA", "μa": "µA" } },
  { units: { mV: .001, V: 1, kV: 1000, "µV": .000001 }, aliases: { mv: "mV", v: "V", kv: "kV", uv: "µV", "μv": "µV" } },
  { units: { ms: .001, s: 1, min: 60, h: 3600 }, aliases: { sec: "s", second: "s", seconds: "s", minutes: "min", hour: "h", hours: "h" } },
  { units: { Pa: 1, kPa: 1000, bar: 100000, psi: 6894.757293168 }, aliases: { pa: "Pa", kpa: "kPa" } },
  { units: { g: .001, kg: 1, t: 1000 }, aliases: { ton: "t", tonne: "t" } },
  { units: { mW: .001, W: 1, kW: 1000, MW: 1000000 }, aliases: { w: "W", kw: "kW" } },
  { units: { mWh: .001, Wh: 1, kWh: 1000, MWh: 1000000 }, aliases: { wh: "Wh", kwh: "kWh" } },
  { units: { mAh: .001, Ah: 1 }, aliases: { mah: "mAh", ah: "Ah" } },
] as const;

function unitInfo(unit?: string | null) {
  const value = (unit ?? "").trim();
  for (const dimension of dimensions) {
    const aliases = dimension.aliases as Record<string, string>;
    const units = dimension.units as Record<string, number>;
    // SI prefixes are case-sensitive: mW and MW differ by 10^9.
    const alias = value === value.toLowerCase() || value.length > 3 || value === "C" || value === "F"
      ? aliases[value.toLowerCase()] : undefined;
    const canonical = Object.prototype.hasOwnProperty.call(units, value) ? value : alias;
    if (canonical) return { dimension, canonical, factor: units[canonical] };
  }
  return undefined;
}

export function compatibleTelemetryUnits(unit?: string | null): string[] {
  const info = unitInfo(unit);
  if (!info) return [unit || "-"];
  return [info.canonical, ...Object.keys(info.dimension.units).filter(key => key !== info.canonical)];
}

export function convertTelemetryNumeric(value: number | null | undefined, from?: string | null, to?: string | null): number | null {
  if (value == null || !Number.isFinite(value)) return null;
  if (!to || to === "-" && (!from || from === "-")) return value;
  if (!from) return null;
  if (from.trim() === to.trim()) return value;
  const source = unitInfo(from), target = unitInfo(to);
  if (!source || !target || source.dimension !== target.dimension) return null;
  if (source.canonical === "°C" || source.canonical === "°F" || source.canonical === "K") {
    const celsius = source.canonical === "°F" ? (value - 32) * 5 / 9 : source.canonical === "K" ? value - 273.15 : value;
    return target.canonical === "°F" ? celsius * 9 / 5 + 32 : target.canonical === "K" ? celsius + 273.15 : celsius;
  }
  return value * source.factor / target.factor;
}
