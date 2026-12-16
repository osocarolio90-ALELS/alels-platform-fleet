import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { api } from "@/lib/api";
import { useAuthStore } from "@/stores/auth-store";
import type { DataSourceOption } from "../../../configuration/data-source/types/device-workspace-data-source";

import type { TimeRange } from "../../utils/analysis-period";
type Relationship = { pairedCount: number; pearson: number | null; conclusion: string };

export function RelationshipsSubtab({ deviceId, range, refreshToken, options }: {
  deviceId: number; range: TimeRange; refreshToken: number;
  options: Pick<DataSourceOption, "selector" | "fieldCode" | "label" | "sourceIoId" | "unit">[];
}) {
  const user = useAuthStore(state => state.user);
  const [firstSelector, setFirstSelector] = useState("");
  const [secondSelector, setSecondSelector] = useState("");
  const [tolerance, setTolerance] = useState(30);
  const first = options.find(option => option.selector === firstSelector);
  const second = options.find(option => option.selector === secondSelector);
  const relationship = useQuery({
    queryKey: ["device-workspace", "analytics", "relationship", user?.id, user?.companyId, user?.role, deviceId,
      firstSelector, secondSelector, tolerance, range, refreshToken],
    queryFn: async ({ signal }) => {
      return (await api.get<Relationship>(`/api/telemetry/devices/${deviceId}/workspace/analytics/relationship`, {
        signal, params: { ...range, fieldA: first!.fieldCode,
          sourceA: first!.sourceIoId || "", unitA: first!.unit || "", fieldB: second!.fieldCode,
          sourceB: second!.sourceIoId || "", unitB: second!.unit || "", toleranceSeconds: tolerance },
      })).data;
    },
    enabled: !!user && !!first && !!second && first.selector !== second.selector,
    gcTime: 0, retry: false,
  });
  return <div>
    <div className="dw-analytics-controls">
      <label>First parameter<select value={firstSelector} onChange={event => setFirstSelector(event.target.value)}><option value="">Select parameter</option>{options.map(option => <option key={option.selector} value={option.selector}>{option.label} · {option.fieldCode}</option>)}</select></label>
      <label>Second parameter<select value={secondSelector} onChange={event => setSecondSelector(event.target.value)}><option value="">Select parameter</option>{options.map(option => <option key={option.selector} value={option.selector}>{option.label} · {option.fieldCode}</option>)}</select></label>
      <label>Maximum alignment gap<select value={tolerance} onChange={event => setTolerance(Number(event.target.value))}><option value={0}>Same timestamp</option><option value={30}>30 seconds</option><option value={60}>60 seconds</option><option value={300}>5 minutes</option></select></label>
    </div>
    {first && second && first.selector === second.selector && <p>Select two different parameters.</p>}
    {relationship.isLoading && <p role="status">Aligning recorded samples…</p>}
    {relationship.isError && <p role="alert">Relationship analysis could not be loaded. Try a shorter period or Refresh.</p>}
    {relationship.data && <div className="dw-analytics-summary"><div><strong>{relationship.data.pairedCount}</strong><span>Aligned sample pairs</span></div><div><strong>{relationship.data.pearson == null ? "Insufficient evidence" : relationship.data.pearson.toFixed(3)}</strong><span>Pearson correlation</span></div><p>{relationship.data.conclusion}</p></div>}
  </div>;
}
