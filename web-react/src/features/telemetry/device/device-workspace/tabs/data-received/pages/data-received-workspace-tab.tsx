import { useEffect } from "react";

import { useDevicePresence } from "../../telemetry/hooks/use-device-presence";
import { useWorkspaceTelemetry } from "../../telemetry/hooks/use-workspace-telemetry";
import { DataReceivedPanel } from "../components/data-received-panel";

type Props = { deviceId: number; live: boolean; refreshToken: number };

export function DataReceivedWorkspaceTab({ deviceId, live, refreshToken }: Props) {
  const query = useWorkspaceTelemetry(deviceId, live);
  const online = useDevicePresence(query.data);
  useEffect(() => { if (refreshToken > 0) void query.refetch(); }, [refreshToken]);
  if (!query.data) return <div className="dw-state"><h2>{query.isLoading ? "Loading received data..." : "Received data cannot be loaded"}</h2></div>;
  return <div className="dw-data-received-layout"><DataReceivedPanel key={deviceId} data={query.data} online={online} live={live} refreshToken={refreshToken}/></div>;
}
