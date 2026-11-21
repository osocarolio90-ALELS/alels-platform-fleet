import type { TripJourney, TripListResponse, TripPoint } from "../types/device-workspace-trip-route";

export function journeyCards(response?: TripListResponse): TripJourney[] {
  return (response?.journeys ?? []).map(journey => ({ ...journey.trip, idleDetails: journey.idleDetails }));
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
