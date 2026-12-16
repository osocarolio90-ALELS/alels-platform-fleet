import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { api } from "@/lib/api";
import { Button } from "@/components/ui/button";
import type { SavedRun } from "../../types/saved-run";

type Entry = { id: string; from: string; to: string; createdAt: string };

export function ReportsSubtab({ deviceId, scope, refreshToken }: { deviceId: number; scope: string; refreshToken: number }) {
  const [selected, setSelected] = useState("");
  const base = `/api/telemetry/devices/${deviceId}/workspace/analytics/runs`;
  const history = useQuery({ queryKey: ["analytics-runs", scope, refreshToken], gcTime: 0, retry: false,
    queryFn: async ({ signal }) => (await api.get<Entry[]>(base, { signal })).data });
  const report = useQuery({ queryKey: ["analytics-run", scope, selected], enabled: !!selected, gcTime: 0, retry: false,
    queryFn: async ({ signal }) => (await api.get<SavedRun>(`${base}/${selected}`, { signal })).data });
  return <section className="dw-analysis-card"><h3>Saved analyses</h3>
    {history.isLoading && <p role="status">Loading saved analyses…</p>}
    {history.isError && <p role="alert">Saved analyses could not be loaded.</p>}
    {history.isSuccess && !history.data.length && <p>Run an analysis in Historical to save your first result.</p>}
    <ul>{history.data?.map(entry => <li key={entry.id}><Button variant="outline" onClick={() => setSelected(entry.id)}>{entry.from} – {entry.to}</Button></li>)}</ul>
    {report.isLoading && <p role="status">Loading evidence…</p>}
    {report.isError && <p role="alert">This analysis could not be opened.</p>}
    {report.data && <div><h3>Saved evidence</h3><p>{report.data.configuration.from} – {report.data.configuration.to} (exclusive)</p>
      <div className="dw-analytics-table"><table><thead><tr>{["Parameter","Unit","Valid","Missing or conflicting","Minimum","Median","Maximum"].map(label => <th key={label}>{label}</th>)}</tr></thead>
      <tbody>{report.data.series.map(({ parameter, history }) => <tr key={JSON.stringify(parameter)}>{[parameter.field, parameter.unit, history.validCount, history.missingCount, history.minimum, history.median, history.maximum].map((value, index) => <td key={index}>{value ?? "—"}</td>)}</tr>)}</tbody></table></div>
      <h3>Analysis Summary</h3><p>{report.data.diagnosticConfidence}</p>
      <dl>{report.data.summary.map(section => <div key={section.title}><dt>{section.title}</dt><dd>{section.text}</dd></div>)}</dl>
    </div>}
  </section>;
}
