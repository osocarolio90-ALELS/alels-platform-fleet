import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Bell } from "lucide-react";
import { useState } from "react";
import { api } from "@/lib/api";
import { useAuthStore } from "@/stores/auth-store";
import { Button } from "@/components/ui/button";
import "./device-notification-bell.css";

type Notification = { id: number; eventCreatedAt: string; occurredAt: string; severity: string; title: string; message: string | null; readAt: string | null };
type Page = { notifications: Notification[]; unreadCount: number; hasMore: boolean };

export function DeviceNotificationBell({ deviceId, refreshToken }: { deviceId: number; refreshToken: number }) {
  const user = useAuthStore(state => state.user);
  const queryClient = useQueryClient();
  const [open, setOpen] = useState(false);
  const base = `/api/telemetry/devices/${deviceId}/workspace/analytics/notifications`;
  const key = ["device-workspace", "analytics", "notifications", user?.id, user?.companyId, user?.role, deviceId, refreshToken];
  const query = useQuery({ queryKey: key, queryFn: async () => (await api.get<Page>(base)).data,
    enabled: !!user && Number.isSafeInteger(deviceId) && deviceId > 0, gcTime: 0, refetchOnMount: "always", retry: false });
  const mark = useMutation({ mutationFn: async (notification: Notification) => {
    await api.post(`${base}/${notification.id}/read`, null, { params: { createdAt: notification.eventCreatedAt } });
  }, onSuccess: () => queryClient.invalidateQueries({ queryKey: key }) });
  const markAll = useMutation({ mutationFn: async () => { await api.post(`${base}/read-all`); },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: key }) });
  return <div className="dw-notification-bell">
    <Button type="button" variant="outline" aria-label={`Notifications${query.data ? `, ${query.data.unreadCount} unread` : ""}`} aria-expanded={open}
      onClick={() => setOpen(value => !value)}><Bell className="h-4 w-4"/>{query.data?.unreadCount ? <span className="dw-notification-count">{query.data.unreadCount}</span> : null}</Button>
    {open && <section className="dw-notification-list" aria-label="Device notifications">
      <div className="dw-notification-head"><strong>Device notifications</strong><Button type="button" variant="outline" disabled={!query.data?.unreadCount || markAll.isPending} onClick={() => markAll.mutate()}>Mark all read</Button></div>
      {query.isLoading && <p role="status">Loading notifications…</p>}
      {query.isError && <p role="alert">Notifications could not be loaded. Try Refresh.</p>}
      {!query.isLoading && !query.isError && !query.data?.notifications.length && <p>No Warning or Urgent notifications for this device.</p>}
      {query.data?.notifications.map(notification => <article key={`${notification.eventCreatedAt}-${notification.id}`} className={notification.readAt ? "read" : "unread"}>
        <div><strong>{notification.severity} · {notification.title}</strong><time dateTime={notification.occurredAt}>{new Date(notification.occurredAt).toLocaleString()}</time></div>
        {notification.message && <p>{notification.message}</p>}
        {!notification.readAt && <button type="button" disabled={mark.isPending} onClick={() => mark.mutate(notification)}>Mark read</button>}
      </article>)}
      {query.data?.hasMore && <p>Showing the 50 most recent notifications.</p>}
      {(mark.isError || markAll.isError) && <p role="alert">Read status could not be saved.</p>}
    </section>}
  </div>;
}
