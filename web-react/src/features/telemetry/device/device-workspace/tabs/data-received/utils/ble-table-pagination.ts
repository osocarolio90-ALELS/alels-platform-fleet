import type { EyeBeaconCard, EyeBeaconPage } from "../types/eyebeacon";

export const BLE_TABLE_PAGE_SIZES = [15, 25, 50, 75, 100] as const;

export function receivedBleRows(pages: readonly EyeBeaconPage[]): EyeBeaconCard[] {
  const rows = new Map<string, EyeBeaconCard>();
  for (const page of pages) for (const card of page.beacons) {
    if (![548, 10500].includes(card.source.ioId)) continue;
    const key = `${card.source.telemetryId}:${card.source.ioId}:${card.source.blockIndex}`;
    if (!rows.has(key)) rows.set(key, card);
  }
  return [...rows.values()];
}

export function bleTablePage(rows: readonly EyeBeaconCard[], requestedPage: number, size: number) {
  const pageSize = BLE_TABLE_PAGE_SIZES.includes(size as typeof BLE_TABLE_PAGE_SIZES[number]) ? size : 15;
  const totalPages = Math.ceil(rows.length / pageSize);
  const page = Math.max(0, Math.min(Number.isFinite(requestedPage) ? Math.floor(requestedPage) : 0, Math.max(0, totalPages - 1)));
  return { page, totalPages, rows: rows.slice(page * pageSize, (page + 1) * pageSize) };
}
