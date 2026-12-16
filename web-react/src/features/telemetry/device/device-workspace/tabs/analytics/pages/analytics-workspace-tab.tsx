import { useMutation, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { DateTimeField } from "@/components/ui/date-time-field";
import { DataTablePagination } from "@/components/data-table/data-table-pagination";
import { isAxiosError } from "axios";
import { api } from "@/lib/api";
import { useAuthStore } from "@/stores/auth-store";
import { HistoricalChart } from "../components/historical-chart";
import { ParameterLog } from "../components/parameter-log";
import { EventsSubtab } from "../subtabs/events/events-subtab";
import { RelationshipsSubtab } from "../subtabs/relationships/relationships-subtab";
import { localFields, parseLocalTime, type TimeRange } from "../utils/analysis-period";
import { ReportsSubtab } from "../subtabs/reports/reports-subtab";
import type { History, SavedRun } from "../types/saved-run";
import "../analytics.css";

const tabs = ["Overview", "Historical", "Events", "Rules", "Templates", "Schedules", "Reports", "AI Inbox", "AI Assistant"] as const;
const maxParameters = 8;
type Tab = typeof tabs[number];
type Coverage = { first: string | null; last: string | null; samples: number };
type AvailableParameter = { selector: string; fieldCode: string; label: string; sourceIoId: string; unit: string; samples: number; first: string; last: string };
type Draft = { tab: Tab; ids: string[]; all: boolean; offset: number; startDate: string; startTime: string; endDate: string; endTime: string; separate: boolean };

function calendarValue(date: string, time: string) {
  return date && time ? date.split("/").reverse().join("-") + "T" + time : "";
}

function calendarFields(value: string) {
  const [date = "", time = ""] = value.split("T");
  return { date: date.split("-").reverse().join("/"), time: time.length === 5 ? time + ":00" : time };
}

function defaults(): Draft {
  const end = Date.now(), start = localFields(end - 86_400_000, 420), finish = localFields(end, 420);
  return { tab: "Overview", ids: [], all: false, offset: 420, startDate: start.date, startTime: start.time,
    endDate: finish.date, endTime: finish.time, separate: false };
}

export function AnalyticsWorkspaceTab({ deviceId, refreshToken }: { deviceId: number; refreshToken: number }) {
  const user = useAuthStore(state => state.user);
  if (!user) return <p className="dw-state">Sign in to view Analytics.</p>;
  const scope = JSON.stringify([user.id, user.companyId, user.role, deviceId]);
  return <Workspace key={scope} scope={scope} deviceId={deviceId} refreshToken={refreshToken}/>;
}

function Workspace({ scope, deviceId, refreshToken }: { scope: string; deviceId: number; refreshToken: number }) {
  const storageKey = "alels-analytics-view:" + scope;
  const [draft, setDraft] = useState<Draft>(() => {
    const initial = defaults();
    try {
      const saved = JSON.parse(sessionStorage.getItem(storageKey) ?? "null") as (Partial<Draft> & { hours?: number }) | null;
      if (!saved) return initial;
      return { ...initial, ...saved, all: saved.all ?? saved.hours === -1, tab: saved.tab && tabs.includes(saved.tab) ? saved.tab : initial.tab,
        ids: Array.isArray(saved.ids) ? saved.ids.filter(id => typeof id === "string").slice(0, maxParameters) : [] };
    } catch { return initial; }
  });
  const [search, setSearch] = useState("");
  const [parameterPage, setParameterPage] = useState(1);
  const [parameterPageSize, setParameterPageSize] = useState(10);
  const [previewParameter, setPreviewParameter] = useState("");
  const [error, setError] = useState("");
  const [analysis, setAnalysis] = useState<{ range: TimeRange; ids: string[] }>();
  const markers = useQuery({
    queryKey: ["analytics-markers", scope, analysis?.range, refreshToken],
    enabled: !!analysis && draft.tab === "Historical", gcTime: 0, retry: false,
    queryFn: async ({ signal }) => (await api.get<{ time: string; severity: string; title: string }[]>(
      `/api/telemetry/devices/${deviceId}/workspace/analytics/events`, { signal, params: analysis?.range })).data,
  });
  function update(change: Partial<Draft>) {
    const next = { ...draft, ...change };
    if (next.startDate !== draft.startDate || next.startTime !== draft.startTime ||
        next.endDate !== draft.endDate || next.endTime !== draft.endTime || next.offset !== draft.offset) {
      setSearch("");
      setParameterPage(1);
      setPreviewParameter("");
    }
    setDraft(next);
    try { sessionStorage.setItem(storageKey, JSON.stringify(next)); } catch { /* Storage may be disabled. */ }
  }
  const base = `/api/telemetry/devices/${deviceId}/workspace/analytics`;
  const coverage = useQuery({ queryKey: ["analytics-coverage", scope, refreshToken], gcTime: 0, retry: false,
    queryFn: async ({ signal }) => (await api.get<Coverage>(`${base}/coverage`, { signal })).data,
    enabled: draft.tab === "Overview" || draft.tab === "Historical" });
  const startTime = parseLocalTime(draft.startDate, draft.startTime, draft.offset);
  const endTime = parseLocalTime(draft.endDate, draft.endTime, draft.offset);
  const inventoryRange = Number.isFinite(startTime) && Number.isFinite(endTime) && startTime < endTime
    ? { from: new Date(startTime).toISOString(), to: new Date(endTime).toISOString() } : undefined;
  const options = useQuery({ queryKey: ["analytics-options", scope, inventoryRange, refreshToken],
    queryFn: async ({ signal }) => (await api.get<AvailableParameter[]>(`${base}/parameters`, { signal, params: inventoryRange })).data,
    enabled: draft.tab === "Historical" && !!inventoryRange, gcTime: 0, retry: false });
  const available = options.data ?? [];
  const chosen = available.filter(option => draft.ids.includes(option.selector));
  const filtered = available.filter(option => [option.label, option.fieldCode, option.sourceIoId, option.unit]
    .join(" ").toLowerCase().includes(search.trim().toLowerCase()));
  const page = Math.min(parameterPage, Math.max(1, Math.ceil(filtered.length / parameterPageSize)));
  const visibleParameters = filtered.slice((page - 1) * parameterPageSize, page * parameterPageSize);
  const save = useMutation({
    mutationFn: async ({ range, ids }: { range: TimeRange; ids: string[] }): Promise<Omit<SavedRun, "id"> & { id: string | null }> => {
      const parameters = available.filter(option => ids.includes(option.selector)).map(option => ({
        field: option.fieldCode, source: option.sourceIoId ?? "", unit: option.unit ?? "",
      }));
      const base = `/api/telemetry/devices/${deviceId}/workspace/analytics`;
      try {
        return (await api.post<SavedRun>(`${base}/runs`, {
          ...range, parameters, offsetMinutes: draft.offset, separate: draft.separate,
        })).data;
      } catch (error) {
        if (!isAxiosError(error) || ![404, 500, 503].includes(error.response?.status ?? 0)) throw error;
        const series = await Promise.all(parameters.map(async parameter => ({
          parameter,
          history: (await api.get<History>(`${base}/history`, { params: { ...range, ...parameter } })).data,
        })));
        return { id: null, configuration: range, diagnosticConfidence: "Insufficient Data", series,
          summary: [
            { title: "Data & Graph Explanation", text: `${range.from} to ${range.to} (exclusive), using vehicle timestamps.` },
            { title: "Findings", text: series.map(({ parameter, history }) => `${parameter.field}: ${history.validCount} valid timestamps.`).join(" ") },
            { title: "Root Cause Analysis", text: "The available observations cannot confirm a cause." },
            { title: "Impact & Risk", text: "Risk remains undetermined." },
            { title: "Decision", text: "Review the recorded observations for this device." },
            { title: "Solution & Recommendation", text: "Check relevant device events or select additional parameters." },
          ] };
      }
    },
    onSuccess: (_, input) => setAnalysis(input),
  });
  const series = (save.data?.series ?? []).map(({ parameter, history }) => {
    const option = available.find(item => item.fieldCode === parameter.field &&
      (item.sourceIoId ?? "") === parameter.source && (item.unit ?? "") === parameter.unit);
    return { option: option ?? { selector: JSON.stringify(parameter), label: parameter.field, unit: parameter.unit }, history };
  });
  function selectAllTime(offset = draft.offset) {
    if (!coverage.data?.first || !coverage.data.last) return;
    const start = localFields(Date.parse(coverage.data.first), offset);
    const end = localFields(Math.floor(Date.parse(coverage.data.last) / 1000) * 1000 + 1000, offset);
    update({ tab: "Historical", all: true, offset, startDate: start.date, startTime: start.time, endDate: end.date, endTime: end.time });
  }
  function displayTime(timestamp: string) {
    const { date, time } = localFields(Date.parse(timestamp), draft.offset);
    return `${date} ${time} (UTC${draft.offset ? "+" + draft.offset / 60 : ""})`;
  }
  function analyze() {
    const from = parseLocalTime(draft.startDate, draft.startTime, draft.offset);
    const to = parseLocalTime(draft.endDate, draft.endTime, draft.offset);
    if (!Number.isFinite(from) || !Number.isFinite(to) || from >= to) {
      setError("Choose a valid start and end using the calendar."); return;
    }
    if (!chosen.length) { setError("Select at least one available parameter."); return; }
    setError("");
    save.mutate({ range: { from: new Date(from).toISOString(), to: new Date(to).toISOString() }, ids: chosen.map(option => option.selector) });
  }

  return <section className="dw-panel dw-analytics">
    <header><h2>Intelligent Analytics</h2><p>Vehicle analytics and diagnostic intelligence</p></header>
    <nav className="dw-analytics-subtabs" aria-label="Analytics views">{tabs.map(tab =>
      <button key={tab} type="button" aria-current={draft.tab === tab ? "page" : undefined} className={draft.tab === tab ? "active" : ""} onClick={() => update({ tab })}>{tab}</button>)}</nav>
    {draft.tab === "Overview" && <>
      <section className="dw-analysis-card"><h3>Telemetry coverage</h3>
        {coverage.isLoading && <p role="status">Loading device telemetry coverage…</p>}
        {coverage.isError && <p role="alert">Device telemetry coverage could not be loaded.</p>}
        {coverage.data?.first && coverage.data.last ? <>
          <p>{coverage.data.samples.toLocaleString()} stored records with numeric parameters.</p>
          <p>{displayTime(coverage.data.first)} – {displayTime(coverage.data.last)}</p>
          <Button onClick={() => selectAllTime()}>Open Historical</Button>
        </> : coverage.isSuccess && <p>No numeric telemetry has been recorded for this device.</p>}
      </section>
      <section className="dw-analysis-card"><h3>Recent device events</h3><EventsSubtab deviceId={deviceId} days={7} refreshToken={refreshToken}/></section>
    </>}
    {draft.tab === "Events" && <EventsSubtab deviceId={deviceId} days={7} refreshToken={refreshToken}/>}
    {draft.tab === "Historical" && <div className="dw-analysis-layout">
      <section className="dw-analysis-card"><h3>Analysis period</h3>
        <div className="dw-analytics-controls dw-analytics-period">
          <DateTimeField label="From" value={calendarValue(draft.startDate, draft.startTime)} onChange={value => {
            const { date, time } = calendarFields(value);
            update({ startDate: date, startTime: time, all: false });
          }}/>
          <DateTimeField label="To" value={calendarValue(draft.endDate, draft.endTime)} onChange={value => {
            const { date, time } = calendarFields(value);
            update({ endDate: date, endTime: time, all: false });
          }}/>
          <label>Timezone<select value={draft.offset} onChange={event => {
            const offset = Number(event.target.value);
            if (draft.all && coverage.data?.first && coverage.data.last) selectAllTime(offset);
            else update({ offset, all: false });
          }}><option value={420}>Asia/Jakarta (UTC+07:00)</option><option value={480}>UTC+08:00</option><option value={540}>UTC+09:00</option><option value={0}>UTC</option></select></label>
          <Button type="button" aria-pressed={draft.all} variant={draft.all ? "default" : "outline"} disabled={!coverage.data?.first} onClick={() => selectAllTime()}>All</Button>
        </div>
        </section><section className="dw-analysis-card"><h3>Parameters ({chosen.length} selected)</h3>
        {options.isLoading && <p role="status">Loading parameters…</p>}
        {options.isError && <p role="alert">Parameters could not be loaded. Use Refresh to retry.</p>}
        {!inventoryRange && <p>Choose a valid start and end to load parameter availability.</p>}
        {options.isSuccess && !available.length && <p>No numeric telemetry matches this device and period.</p>}
        {options.isSuccess && available.length > 0 && <p>{available.length} parameters recorded in this period. Counts show distinct vehicle timestamps for each parameter.</p>}
        <div className="dw-analysis-presets">
          <input aria-label="Search parameters" placeholder="Search parameters" value={search} onChange={event => { setSearch(event.target.value); setParameterPage(1); }}/>
          <Button variant="outline" disabled={!filtered.length || filtered.length > maxParameters}
            onClick={() => update({ ids: filtered.map(option => option.selector) })}>Select all matching</Button>
          <Button variant="outline" onClick={() => { update({ ids: [] }); setSearch(""); setParameterPage(1); }}>Clear</Button>
          <label>Rows per page <select value={parameterPageSize} onChange={event => { setParameterPageSize(Number(event.target.value)); setParameterPage(1); }}>
            {[10, 25, 50].map(size => <option key={size}>{size}</option>)}
          </select></label>
        </div>
        <p>Up to {maxParameters} parameters per analysis.</p>
        {!chosen.length && <p>Select at least one parameter, then choose Analyze to load telemetry for this device.</p>}
        {available.length > 0 && <>
          <div className="dw-analytics-table"><table>
            <thead><tr><th>Analyze</th><th>Parameter</th><th>IO</th><th>Unit</th><th>Timestamps</th><th>First</th><th>Last</th></tr></thead>
            <tbody>{visibleParameters.map(option => <tr key={option.selector}>
              <td><input type="checkbox" aria-label={`Analyze ${option.label} IO ${option.sourceIoId} ${option.unit}`}
                checked={draft.ids.includes(option.selector)} disabled={!draft.ids.includes(option.selector) && chosen.length >= maxParameters}
                onChange={event => update({ ids: event.target.checked ? [...chosen.map(item => item.selector), option.selector] : draft.ids.filter(id => id !== option.selector) })}/></td>
              <td><Button variant="outline" size="sm" onClick={() => setPreviewParameter(option.selector)}>{option.label}</Button></td>
              <td>{option.sourceIoId || "—"}</td><td>{option.unit || "—"}</td><td>{option.samples.toLocaleString()}</td>
              <td>{displayTime(option.first)}</td><td>{displayTime(option.last)}</td>
            </tr>)}</tbody>
          </table></div>
          {!filtered.length && <p>No parameters match the search.</p>}
          <DataTablePagination page={page} pageSize={parameterPageSize} totalRows={available.length} filteredRows={filtered.length} onPageChange={setParameterPage}/>
        </>}
        {available.length > 0 && inventoryRange && <ParameterLog key={JSON.stringify([inventoryRange, refreshToken, previewParameter])}
          base={base} scope={scope} range={inventoryRange} parameters={available} initialSelection={previewParameter} formatTime={displayTime}/>}
        <div className="dw-analysis-presets"><Button disabled={save.isPending} onClick={analyze}>Analyze</Button><Button variant="outline" onClick={() => { update({ ...defaults(), tab: "Historical" }); setAnalysis(undefined); save.reset(); setError(""); setSearch(""); }}>Reset</Button></div>
        {error && <p role="alert">{error}</p>}{save.isPending && <p role="status">Analyzing and saving telemetry evidence…</p>}{save.isError && <p role="alert">Analysis could not be saved. Try a shorter interval or retry.</p>}
      </section>
      {analysis && <><section className="dw-analysis-card"><h3>Telemetry chart</h3>
        {save.data?.id === null && <p role="status">Preview only. Analysis storage is unavailable, so this result will not appear in Reports.</p>}
        {save.data && series.every(({ history }) => history.points.length === 0) && <p>No observations match the selected device, parameters, and period.</p>}
        <div className="dw-analysis-presets"><Button variant={draft.separate ? "outline" : "default"} onClick={() => update({ separate: false })}>Combined Chart</Button><Button variant={draft.separate ? "default" : "outline"} onClick={() => update({ separate: true })}>Separate Charts</Button></div>
        <HistoricalChart key={JSON.stringify(analysis.range)} range={analysis.range} separate={draft.separate} offset={draft.offset}
          markers={markers.data ?? []}
          series={series.map(({ option, history }) => ({ id: option.selector, label: option.label, unit: option.unit, points: history.points }))}
          onAnalyze={range => { if (!save.isPending) save.mutate({ ...analysis, range }); }}/>
        {markers.isError && <p role="status">Event markers are unavailable for this period.</p>}
        </section><section className="dw-analysis-card"><details open><summary>Parameter statistics</summary><div className="dw-analytics-table"><table><thead><tr>{["Parameter", "Unit", "Valid", "Missing or conflicting", "Min", "Median", "Max"].map(label => <th key={label}>{label}</th>)}</tr></thead>
          <tbody>{series.map(({ option, history }) => <tr key={option.selector}>{[option.label, option.unit, history.validCount, history.missingCount, history.minimum, history.median, history.maximum].map((value, index) => <td key={index}>{value ?? "—"}</td>)}</tr>)}</tbody></table></div></details>
        </section><section className="dw-analysis-card"><details><summary>Parameter relationships</summary><RelationshipsSubtab deviceId={deviceId} range={analysis.range} refreshToken={refreshToken} options={available}/></details>
      </section></>}
    <aside className="dw-analysis-card"><h3>Analysis Summary</h3>
      {save.data ? <><p>{save.data.diagnosticConfidence}</p>
        <dl>{save.data.summary.map(section => <div key={section.title}><dt>{section.title}</dt><dd>{section.text}</dd></div>)}</dl>
      </> : <p>Select parameters and analyze a period to see the evidence summary.</p>}
    </aside></div>}
    {draft.tab === "Reports" && <ReportsSubtab deviceId={deviceId} scope={scope} refreshToken={refreshToken}/>}
    {!["Overview", "Historical", "Events", "Reports"].includes(draft.tab) && <p role="status">{draft.tab} is currently unavailable for this workspace.</p>}
  </section>;
}
