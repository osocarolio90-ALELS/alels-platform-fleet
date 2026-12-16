import { useState, type CSSProperties } from "react";
import { Button } from "@/components/ui/button";
import { localFields, type TimeRange } from "../utils/analysis-period";

type Series = { id: string; label: string; unit?: string | null; points: { time: string; value: number | null }[] };
const colors = ["#3075ec", "#168458", "#d56817", "#a167ce", "#bf4877", "#187d94", "#81852c", "#886d53"];

export function HistoricalChart({ series, range, separate, offset, markers, onAnalyze }: {
  series: Series[]; range: TimeRange; separate: boolean; offset: number; onAnalyze: (range: TimeRange) => void;
  markers: { time: string; severity: string; title: string }[];
}) {
  const [window, setWindow] = useState({ start: 0, end: 1 });
  const [hidden, setHidden] = useState<string[]>([]);
  const [cursor, setCursor] = useState<{ chart: string; time: number }>();
  const origin = Date.parse(range.from), duration = Date.parse(range.to) - origin;
  const timeAt = (fraction: number) => Math.round(origin + fraction * duration);
  const visible = series.map((item, index) => ({ ...item, color: colors[index] })).filter(item => !hidden.includes(item.id));
  const span = window.end - window.start;
  function move(start: number, width: number) {
    start = Math.max(0, Math.min(1 - width, start));
    setWindow({ start, end: start + width });
    setCursor(undefined);
  }
  function formatTime(timestamp: number) {
    const fields = localFields(timestamp, offset);
    return fields.date + " " + fields.time;
  }
  if (!series.length) return null;
  return <div>
    <div className="dw-analysis-presets">
      <Button variant="outline" onClick={() => move(window.start + span / 4, Math.max(Math.min(1, 1000 / duration), span / 2))}>Zoom in</Button>
      <Button variant="outline" onClick={() => move(window.start - span / 2, Math.min(1, span * 2))}>Zoom out</Button>
      <Button variant="outline" onClick={() => move(window.start - span / 4, span)}>Pan earlier</Button>
      <Button variant="outline" onClick={() => move(window.start + span / 4, span)}>Pan later</Button>
      <Button variant="outline" onClick={() => move(0, 1)}>Reset zoom</Button>
      <Button variant="outline" disabled={span === 1 || timeAt(window.start) >= timeAt(window.end)} onClick={() => onAnalyze({ from: new Date(timeAt(window.start)).toISOString(), to: new Date(timeAt(window.end)).toISOString() })}>Analyze Visible Range</Button>
    </div>
    <div className="dw-analysis-presets">
      <label>Visible start <input type="range" min={0} max={1000} value={window.start * 1000} onChange={event => setWindow({ ...window, start: Math.min(window.end - .001, Number(event.target.value) / 1000) })}/></label>
      <label>Visible end <input type="range" min={0} max={1000} value={window.end * 1000} onChange={event => setWindow({ ...window, end: Math.max(window.start + .001, Number(event.target.value) / 1000) })}/></label>
    </div>
    <div className="dw-analysis-presets">{series.map((item, index) => <label key={item.id}><input type="checkbox" checked={!hidden.includes(item.id)} onChange={() => setHidden(hidden.includes(item.id) ? hidden.filter(id => id !== item.id) : [...hidden, item.id])}/><strong data-preserve-tone style={{ color: colors[index] }}> ● </strong>{item.label} {item.unit}</label>)}</div>
    {(separate ? visible.map(item => [item]) : [visible]).filter(group => group.length).map(group => {
      const from = timeAt(window.start), to = timeAt(window.end);
      const top = 34, bottom = 245, right = 970;
      const traces = group.map(item => ({ ...item, segments: plotSegments(item.points, from, to) }));
      const units = [...new Set(traces.map(item => item.unit ?? ""))];
      const left = 22 + units.length * 58;
      const x = (time: number) => left + (time - from) / (to - from) * (right - left);
      const scales = units.map(unit => {
        const values = traces.filter(item => (item.unit ?? "") === unit)
          .flatMap(item => item.segments.flat().map(point => point.value));
        return { unit, ...valueExtent(values) };
      });
      const tickCount = 4;
      const ticks = Array.from({ length: tickCount + 1 }, (_, index) => index / tickCount);
      const chartId = group.map(item => item.id).join(",");
      const activeTime = cursor?.chart === chartId ? cursor.time : undefined;
      const observed = new Map<number, { id: string; label: string; unit?: string | null; color: string; value: number; y: number }[]>();
      for (const item of traces) {
        const scale = scales.find(entry => entry.unit === (item.unit ?? ""))!;
        for (const point of item.segments.flat()) {
          const values = observed.get(point.index) ?? [];
          values.push({ id: item.id, label: item.label, unit: item.unit, color: item.color, value: point.value,
            y: bottom - (point.value - scale.min) / (scale.max - scale.min) * (bottom - top) });
          observed.set(point.index, values);
        }
      }
      const timestamps = [...observed.keys()].sort((a, b) => a - b);
      const activePoints = activeTime === undefined ? [] : observed.get(activeTime) ?? [];
      const activeX = activeTime === undefined ? 0 : x(activeTime);
      return <figure className="dw-analytics-chart" key={chartId}>
        <div className="dw-chart-scroll">
        <div className="dw-chart-layer">
        <svg data-preserve-tone viewBox="0 0 1000 320" role="img" aria-label={`Telemetry values by timestamp: ${group.map(item => item.label).join(", ")}`}
          tabIndex={timestamps.length ? 0 : undefined}
          onKeyDown={event => {
            if (!timestamps.length || !["ArrowLeft", "ArrowRight", "Escape"].includes(event.key)) return;
            event.preventDefault();
            if (event.key === "Escape") { setCursor(undefined); return; }
            const current = activeTime === undefined ? -1 : timestamps.indexOf(activeTime);
            const step = event.key === "ArrowLeft" ? -1 : 1;
            setCursor({ chart: chartId, time: timestamps[Math.max(0, Math.min(timestamps.length - 1, current + step))] });
          }}
          onBlur={() => setCursor(undefined)}
          onPointerMove={event => {
            const box = event.currentTarget.getBoundingClientRect();
            const pointerX = (event.clientX - box.left) / box.width * 1000;
            const pointerY = (event.clientY - box.top) / box.height * 320;
            if (!timestamps.length || pointerX < left || pointerX > right || pointerY < top || pointerY > bottom) {
              setCursor(undefined);
              return;
            }
            const target = from + (pointerX - left) / (right - left) * (to - from);
            const time = nearestTimestamp(timestamps, target);
            setCursor(previous => previous?.chart === chartId && previous.time === time ? previous : { chart: chartId, time });
          }} onPointerLeave={event => { if (event.pointerType !== "touch") setCursor(undefined); }}>
          {ticks.map(fraction => {
            const y = bottom - fraction * (bottom - top);
            return <line className="dw-chart-grid" key={fraction} x1={left} x2={right} y1={y} y2={y}/>;
          })}
          {scales.map(({ unit, min, max }, index) => {
            const axisX = left - index * 58;
            return <g key={unit}>
              <text textAnchor="end" x={axisX - 6} y={18}>{unit || "Value"}</text>
              <line className="dw-chart-grid" x1={axisX} x2={axisX} y1={top} y2={bottom}/>
              {ticks.map(fraction => {
                const y = bottom - fraction * (bottom - top);
                return <g key={fraction}>
                  <line className="dw-chart-grid" x1={axisX - 4} x2={axisX} y1={y} y2={y}/>
                  <text textAnchor="end" x={axisX - 7} y={y + 4}>{numberLabel.format(min + fraction * (max - min))}</text>
                </g>;
              })}
            </g>;
          })}
          {ticks.map(fraction => {
            const timestamp = Math.round(from + fraction * (to - from));
            const fields = localFields(timestamp, offset);
            const position = x(timestamp);
            const anchor = fraction === 0 ? "start" : fraction === 1 ? "end" : "middle";
            return <g key={fraction}>
              <line className="dw-chart-grid" x1={position} x2={position} y1={top} y2={bottom + 5}/>
              <text textAnchor={anchor} x={position} y={bottom + 20}>
                <tspan x={position}>{fields.time}</tspan>
                <tspan x={position} dy={15}>{fields.date}</tspan>
              </text>
            </g>;
          })}
          <text textAnchor="middle" x={(left + right) / 2} y={307}>Vehicle timestamp</text>
          {markers.map((marker, index) => {
            const time = Date.parse(marker.time);
            if (time < from || time >= to) return null;
            const severity = marker.severity.toUpperCase();
            return <line className="dw-chart-marker" key={index} x1={x(time)} x2={x(time)} y1={top} y2={bottom}
              style={colorStyle(severity === "URGENT" ? "#dc3545" : severity === "WARNING" ? "#d99018" : "var(--dw-muted)")}>
              <title>{marker.severity} · {marker.title} · {formatTime(time)}</title>
            </line>;
          })}
          {traces.map(item => {
            const scale = scales.find(entry => entry.unit === (item.unit ?? ""))!;
            const y = (value: number) => bottom - (value - scale.min) / (scale.max - scale.min) * (bottom - top);
            return <g key={item.id} style={colorStyle(item.color)}>{item.segments.map((points, index) => {
              const drawn = downsample(points, 160);
              return <g key={index}>
                {drawn.length > 1 && <polyline className="dw-chart-trace" points={drawn.map(point => [x(point.index), y(point.value)].join(",")).join(" ")}/>}
                {drawn.map(point => <circle className="dw-chart-point" key={point.index} cx={x(point.index)} cy={y(point.value)} r={drawn.length > 200 ? 2.4 : 3.6}>
                  <title>{item.label}: {point.value} {item.unit} · {formatTime(point.index)}</title>
                </circle>)}
              </g>;
            })}</g>;
          })}
          {activePoints.length > 0 && <>
            <line className="dw-chart-guide" x1={activeX} x2={activeX} y1={top} y2={bottom}/>
            {activePoints.map((point, index) => <circle key={`${point.id}-${index}`} className="dw-chart-active-point"
              cx={activeX} cy={point.y} r="5.5" style={colorStyle(point.color)}/>)}
          </>}
        </svg>
        {activeTime !== undefined && activePoints.length > 0 && <div className="dw-chart-tooltip"
          style={activeX > 650 ? { right: `${100 - activeX / 10 + 1}%` } : { left: `${activeX / 10 + 1}%` }}>
          <time dateTime={new Date(activeTime).toISOString()}>{formatTime(activeTime)}</time>
          {activePoints.map((point, index) => <div key={`${point.id}-${index}`} className="dw-chart-tooltip-row">
            <i aria-hidden="true" style={colorStyle(point.color)}/><span>{point.label}</span>
            <strong>{point.value} {point.unit}</strong>
          </div>)}
          {activePoints.length < group.length && <small>Other series have no sample at this timestamp.</small>}
        </div>}
        </div>
        </div>
        <figcaption>{formatTime(from)} – {formatTime(to)}. Parameters with the same unit share a scale.
          {!traces.some(item => item.segments.length) && <div>No samples in the visible period.</div>}
        </figcaption>
      </figure>;
    })}
  </div>;
}

const numberLabel = new Intl.NumberFormat(undefined, { maximumSignificantDigits: 5 });

function nearestTimestamp(timestamps: number[], target: number) {
  let low = 0, high = timestamps.length - 1;
  while (low < high) {
    const middle = Math.floor((low + high) / 2);
    if (timestamps[middle] < target) low = middle + 1;
    else high = middle;
  }
  const before = timestamps[low - 1], after = timestamps[low];
  return low > 0 && Math.abs(before - target) <= Math.abs(after - target) ? before : after;
}

function colorStyle(color: string): CSSProperties {
  return { "--dw-chart-color": color } as CSSProperties;
}

function valueExtent(values: number[]) {
  if (!values.length) return { min: 0, max: 1 };
  const min = Math.min(...values), max = Math.max(...values);
  if (min !== max) return { min, max };
  const padding = Math.max(Math.abs(min) * 0.05, 0.01);
  return { min: min - padding, max: max + padding };
}

function plotSegments(points: Series["points"], from: number, to: number) {
  const samples = points.map(point => ({ index: Date.parse(point.time), value: point.value }));
  const intervals = samples.slice(1).map((point, index) => point.index - samples[index].index)
    .filter(interval => interval > 0).sort((a, b) => a - b);
  const cadence = intervals[Math.floor(intervals.length / 2)] ?? 0;
  // Keep sparse readings visible while breaking lines across extended periods without observations.
  const maximumGap = Math.min(30 * 60_000, Math.max(2 * 60_000, cadence * 5));
  const segments: { index: number; value: number }[][] = [];
  let segment: { index: number; value: number }[] = [];
  function finish() {
    if (segment.length) segments.push(segment);
    segment = [];
  }
  for (const point of samples) {
    if (point.value == null || !Number.isFinite(point.value) || point.index < from || point.index >= to) {
      finish();
      continue;
    }
    const previous = segment.at(-1);
    if (previous && point.index - previous.index > maximumGap) finish();
    segment.push({ index: point.index, value: point.value });
  }
  finish();
  return segments;
}

function downsample(points: { index: number; value: number }[], buckets: number) {
  if (points.length <= buckets * 4) return points;
  const selected: { index: number; value: number }[] = [];
  const width = Math.ceil(points.length / buckets);
  for (let start = 0; start < points.length; start += width) {
    const slice = points.slice(start, start + width);
    const first = slice[0], last = slice[slice.length - 1];
    const low = slice.reduce((a, b) => a.value <= b.value ? a : b);
    const high = slice.reduce((a, b) => a.value >= b.value ? a : b);
    selected.push(...[first, low, high, last].sort((a, b) => a.index - b.index).filter((point, index, ordered) => index === 0 || point.index !== ordered[index - 1].index));
  }
  return selected;
}
