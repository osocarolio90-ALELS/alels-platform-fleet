import { replaceEqualDeep, useQuery } from "@tanstack/react-query";

import { getDeviceWorkspaceTelemetry } from "../api/device-workspace-telemetry-api";
import type { WorkspaceTelemetry } from "../types/device-workspace-telemetry";
import { mergeTelemetrySnapshot } from "../utils/telemetry-snapshot";

export function useWorkspaceTelemetry(deviceId: number, live = false) {
  return useQuery({
    queryKey: ["device-workspace", "telemetry", deviceId],
    queryFn: () => getDeviceWorkspaceTelemetry(deviceId),
    enabled: Number.isSafeInteger(deviceId) && deviceId > 0,
    refetchInterval: live ? 1_000 : false,
    refetchIntervalInBackground: true,
    structuralSharing: (previous, current) => replaceEqualDeep(previous,
      mergeTelemetrySnapshot(previous as WorkspaceTelemetry | undefined, current as WorkspaceTelemetry)),
  });
}
