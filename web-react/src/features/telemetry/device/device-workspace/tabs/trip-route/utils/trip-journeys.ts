import type { TripJourney, TripListResponse, TripPoint } from "../types/device-workspace-trip-route";

export function journeyCards(response?: TripListResponse): TripJourney[] {
  return (response?.journeys ?? []).map(journey => ({ ...journey.trip, idleDetails: journey.idleDetails }));
}

export const tripStatusOptions = [
  { value: "ALL", label: "All Status" },
  { value: "COMPLETED", label: "Completed" },
  { value: "COMPLETED_TRIP_IDLE", label: "Completed Trip/Idle" },
  { value: "COMPLETED_STOP", label: "Completed Stop" },
  { value: "IN_PROGRESS", label: "In Progress" },
] as const;

export function matchesTripStatus(trip: Pick<TripJourney, "status" | "type">, filter: string) {
  switch (filter) {
    case "ALL": return true;
    case "COMPLETED_TRIP_IDLE": return trip.status === "COMPLETED" && (trip.type === "TRIP" || trip.type === "IDLE");
    case "COMPLETED_STOP": return trip.status === "COMPLETED" && trip.type === "STOP";
    default: return trip.status === filter;
  }
}

export function idleMetrics(trip: TripJourney) {
  const sum = (key: "fuelConsumption" | "fuelCost") => trip.idleDetails.every(idle =>
    idle[key] != null && Number.isFinite(idle[key]) && idle[key]! >= 0)
    ? trip.idleDetails.reduce((total, idle) => total + idle[key]!, 0) : null;
  return {
    count: trip.idleDetails.length,
    durationSeconds: trip.idleDetails.reduce((total, idle) => total + idle.durationSeconds, 0),
    fuelConsumption: sum("fuelConsumption"),
    fuelCost: sum("fuelCost"),
  };
}

/** Shared boundary samples belong to both route geometries but occur once on the playback timeline. */
export function journeyPlaybackPoints(routes: readonly TripPoint[][]) {
  const seen = new Set<number>();
  return routes.flatMap((route, routeIndex) => route.filter(point => {
    if (seen.has(point.telemetryId)) return false;
    seen.add(point.telemetryId);
    return true;
  }).map(point => ({ routeIndex, point })));
}
