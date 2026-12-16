export type History = { points: { time: string; value: number | null }[]; validCount: number; missingCount: number; minimum: number | null; maximum: number | null; median: number | null };
export type SavedRun = {
  id: string;
  configuration: { from: string; to: string };
  diagnosticConfidence: string;
  summary: { title: string; text: string }[];
  series: { parameter: { field: string; source: string; unit: string }; history: History }[];
};
