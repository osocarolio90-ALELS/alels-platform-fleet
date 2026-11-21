import type { InstrumentMapping, WorkspaceDataParameter } from "../types/device-workspace-telemetry";

export const BOTTOM_INSTRUMENT_COUNT = 14;

export function selectBottomInstrumentSource(mapping: InstrumentMapping, source?: {
  fieldCode: string; label: string; sourceIoId?: string | null; unit?: string | null;
}): InstrumentMapping {
  return {
    ...mapping,
    primaryFieldCode: source?.fieldCode || null,
    primaryParameterId: source?.sourceIoId || null,
    label: source?.label || mapping.slot,
    unit: source?.unit && source.unit !== "-" ? source.unit : null,
    fallbackFieldCode: null,
    fallbackParameterId: null,
  };
}

/** A selected source is the field/IO pair, never another field with the same name or IO. */
export function resolveBottomInstrument(parameters: readonly WorkspaceDataParameter[], mapping: InstrumentMapping): WorkspaceDataParameter | undefined {
  const field = mapping.primaryFieldCode?.toLowerCase();
  const io = mapping.primaryParameterId || "";
  if (!field && !io) return undefined;
  const matches = parameters.filter(parameter =>
    (!field || parameter.fieldCode.toLowerCase() === field) && (parameter.parameterId || "") === io);
  return matches.length === 1 ? matches[0] : undefined;
}

/** Preserve saved sources and expose the remaining configurable cards without inventing measurements. */
export function completeBottomInstruments(items: readonly InstrumentMapping[]): InstrumentMapping[] {
  const result = items.slice(0, BOTTOM_INSTRUMENT_COUNT);
  for (let slot = 1; result.length < BOTTOM_INSTRUMENT_COUNT; slot++) {
    const name = `BOTTOM_${String(slot).padStart(2, "0")}`;
    if (!result.some(item => item.slot === name)) result.push({ slot: name, label: `Bottom Card ${result.length + 1}` });
  }
  return result;
}
