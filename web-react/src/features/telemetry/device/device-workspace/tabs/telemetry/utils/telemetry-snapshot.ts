import type { WorkspaceDataParameter, WorkspaceTelemetry } from "../types/device-workspace-telemetry";

function hasValue(value: unknown): boolean {
  if (value == null) return false;
  if (typeof value === "number") return Number.isFinite(value);
  if (typeof value !== "string") return true;
  return !["", "-", "–", "—", "n/a", "null", "undefined", "waiting for data", "nan", "infinity", "-infinity"].includes(value.trim().toLowerCase());
}

function parameterKey(parameter: WorkspaceDataParameter): string {
  // One source IO can expose several normalized fields; retain each field independently.
  return `${parameter.fieldCode.toLowerCase()}:${parameter.parameterId ?? ""}`;
}

function hasMeasurement(parameter: WorkspaceDataParameter): boolean {
  if (parameter.numericValue != null) return hasValue(parameter.numericValue);
  if (parameter.booleanValue != null) return true;
  return hasValue(parameter.value);
}

function retainMissing<T extends object>(previous: T, current: T): T {
  return { ...previous, ...Object.fromEntries(Object.entries(current).filter(([, value]) => hasValue(value))) };
}

/** Retain measurements in the device query cache, never across different receivers. */
export function mergeTelemetrySnapshot(previous: WorkspaceTelemetry | undefined, current: WorkspaceTelemetry): WorkspaceTelemetry {
  if (!previous || previous.device.id !== current.device.id || previous.device.imei !== current.device.imei) return current;
  const connection = retainMissing(previous.connection, current.connection);
  // Sparse packets with no position cause a derived NO FIX, not a new GNSS measurement.
  if (current.position.latitude == null && current.position.longitude == null && current.position.satellites == null) {
    connection.gnssStatus = previous.connection.gnssStatus;
  }
  return {
    ...current,
    position: retainMissing(previous.position, current.position),
    connection,
    vehicleStatus: current.vehicleStatus && ["STOP", "IDLE", "TRIP"].includes(current.vehicleStatus)
      ? current.vehicleStatus : previous.vehicleStatus,
    dataReceived: mergeMeasurements(previous.dataReceived, current.dataReceived),
    ...(current.instrumentData ? { instrumentData: mergeMeasurements(previous.instrumentData ?? [], current.instrumentData) } : {}),
  };
}

function mergeMeasurements(previous: WorkspaceDataParameter[], current: WorkspaceDataParameter[]): WorkspaceDataParameter[] {
  const parameters = new Map(previous.map(parameter => [parameterKey(parameter), parameter]));
  for (const parameter of current) {
    const key = parameterKey(parameter);
    if (hasMeasurement(parameter) || !parameters.has(key)) parameters.set(key, parameter);
  }
  return [...parameters.values()];
}
