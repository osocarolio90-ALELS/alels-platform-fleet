import type { WorkspacePosition, WorkspaceTrackPoint } from "../types/device-workspace-telemetry";

function valid(latitude?: number | null, longitude?: number | null): boolean {
  return typeof latitude === "number" && Number.isFinite(latitude) && latitude >= -90 && latitude <= 90
    && typeof longitude === "number" && Number.isFinite(longitude) && longitude >= -180 && longitude <= 180
    && !(latitude === 0 && longitude === 0);
}

/** Track entries carry complete GPS pairs from this receiver, unlike a sparse current packet. */
export function vehicleMapPosition(position: WorkspacePosition, track: readonly WorkspaceTrackPoint[]) {
  for (let index = track.length - 1; index >= 0; index--) {
    const point = track[index];
    if (!valid(point.latitude, point.longitude)) continue;
    const current = valid(position.latitude, position.longitude)
      && position.latitude === point.latitude && position.longitude === point.longitude
      && Date.parse(position.deviceTime ?? position.serverTime ?? "") === Date.parse(point.occurredAt);
    return { latitude: point.latitude, longitude: point.longitude, angle: point.angle,
      occurredAt: point.occurredAt, historical: !current };
  }
  if (valid(position.latitude, position.longitude)) {
    return { latitude: position.latitude!, longitude: position.longitude!, angle: position.angle,
      occurredAt: position.deviceTime ?? position.serverTime, historical: false };
  }
  return undefined;
}
