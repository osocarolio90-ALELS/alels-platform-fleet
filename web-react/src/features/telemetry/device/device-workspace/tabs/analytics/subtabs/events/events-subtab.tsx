import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { useAuthStore } from "@/stores/auth-store";

type Event = { id: number; time: string; source: string; code: string; severity: string; title: string; message: string | null };

export function EventsSubtab({ deviceId, days, refreshToken }: { deviceId: number; days: number; refreshToken: number }) {
  const user = useAuthStore(state => state.user);
  const events = useQuery({
    queryKey: ["device-workspace", "analytics", "events", user?.id, user?.companyId, user?.role, deviceId, days, refreshToken],
    queryFn: async () => {
      const to = new Date();
      const from = new Date(to.getTime() - days * 86_400_000);
      return (await api.get<Event[]>(`/api/telemetry/devices/${deviceId}/workspace/analytics/events`,
        { params: { from: from.toISOString(), to: to.toISOString() } })).data;
    },
    retry: false,
    enabled: !!user,
    gcTime: 0,
  });
  if (events.isLoading) return <p role="status">Loading events…</p>;
  if (events.isError) return <p role="alert">Events could not be loaded. Try Refresh.</p>;
  if (!events.data?.length) return <p>No events were recorded in this period.</p>;
  return <div className="dw-analytics-table"><table><thead><tr><th>Vehicle time</th><th>Severity</th><th>Event</th><th>Details</th></tr></thead>
    <tbody>{events.data.map(event => <tr key={`${event.id}-${event.time}`}><td>{new Date(event.time).toLocaleString()}</td><td>{event.severity}</td><td>{event.title || event.code}</td><td>{event.message || "—"}</td></tr>)}</tbody></table>
    {events.data.length > 200 && <p>Showing the 201 most recent events. Select a shorter period to narrow the results.</p>}
  </div>;
}
