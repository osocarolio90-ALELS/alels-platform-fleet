import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { api } from "@/lib/api";
import type { History } from "../types/saved-run";
import type { TimeRange } from "../utils/analysis-period";

type Parameter = { selector: string; label: string; fieldCode: string; sourceIoId: string; unit: string };

export function ParameterLog({ base, scope, range, parameters, initialSelection, formatTime }: {
  base: string; scope: string; range: TimeRange; parameters: Parameter[]; initialSelection: string; formatTime: (time: string) => string;
}) {
  const [selection, setSelection] = useState(initialSelection);
  const parameter = parameters.find(item => item.selector === selection) ?? parameters[0];
  const [pages, setPages] = useState([range.from]);
  const [page, setPage] = useState(0);
  const from = pages[page];
  const query = useQuery({
    queryKey: ["analytics-parameter-log", scope, parameter.selector, from, range.to],
    queryFn: async ({ signal }) => (await api.get<{ rows: History["points"]; nextFrom: string | null }>(`${base}/parameter-log`, {
      signal, params: { from, to: range.to, field: parameter.fieldCode, source: parameter.sourceIoId, unit: parameter.unit },
    })).data,
    retry: false, gcTime: 0,
  });
  return <section aria-label="Parameter log">
    <h3>Parameter log</h3>
    <label>Preview parameter <select value={parameter.selector} onChange={event => { setSelection(event.target.value); setPages([range.from]); setPage(0); }}>
      {parameters.map(item => <option key={item.selector} value={item.selector}>{item.label}{item.sourceIoId ? ` · IO ${item.sourceIoId}` : ""}{item.unit ? ` (${item.unit})` : ""}</option>)}
    </select></label>
    {query.isPending && <p role="status">Loading recorded values…</p>}
    {query.isError && <p role="alert">Recorded values could not be loaded.</p>}
    {query.data && (query.data.rows.length ? <div className="dw-analytics-table"><table>
      <thead><tr><th>Vehicle time</th><th>Value {parameter.unit && `(${parameter.unit})`}</th></tr></thead>
      <tbody>{query.data.rows.map(row => <tr key={row.time}><td title={row.time}>{formatTime(row.time)}</td><td>{row.value ?? "Unavailable"}</td></tr>)}</tbody>
    </table></div> : <p>No recorded values in this period.</p>)}
    <div className="dw-analysis-presets">
      <Button variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
      {pages.map((cursor, index) => index >= page - 2 && index <= page + 2 &&
        <Button key={cursor} variant={index === page ? "default" : "outline"} aria-current={index === page ? "page" : undefined}
          onClick={() => setPage(index)}>{index + 1}</Button>)}
      <span>Page {page + 1}</span>
      <Button variant="outline" disabled={!query.data?.nextFrom} onClick={() => {
        if (!query.data?.nextFrom) return;
        if (pages[page + 1] !== query.data.nextFrom) setPages([...pages.slice(0, page + 1), query.data.nextFrom]);
        setPage(page + 1);
      }}>Next</Button>
    </div>
  </section>;
}
