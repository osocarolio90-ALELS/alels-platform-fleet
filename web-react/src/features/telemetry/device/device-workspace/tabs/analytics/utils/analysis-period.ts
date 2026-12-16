export type TimeRange = { from: string; to: string };

export function parseLocalTime(date: string, time: string, offsetMinutes: number) {
  const match = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(date);
  if (!match || !/^\d{2}:\d{2}:\d{2}$/.test(time)) return NaN;
  const local = `${match[3]}-${match[2]}-${match[1]}T${time}`;
  const instant = Date.parse(local + "Z");
  if (!Number.isFinite(instant) || new Date(instant).toISOString().slice(0, 19) !== local) return NaN;
  return instant - offsetMinutes * 60_000;
}

export function localFields(timestamp: number, offsetMinutes: number) {
  const iso = new Date(timestamp + offsetMinutes * 60_000).toISOString();
  return { date: iso.slice(0, 10).split("-").reverse().join("/"), time: iso.slice(11, 19) };
}
