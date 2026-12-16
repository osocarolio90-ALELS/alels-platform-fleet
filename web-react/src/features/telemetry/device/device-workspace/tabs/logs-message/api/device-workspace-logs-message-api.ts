import{api}from"@/lib/api";import type{Page,PacketDetail,PacketRow,PacketSummary,TrafficRow}from"../types/device-workspace-logs-message";
const base=(id:number)=>`/api/telemetry/devices/${id}/workspace/logs-message`;
export async function getTraffic(id:number,params:Record<string,string|number>){return(await api.get<Page<TrafficRow>>(`${base(id)}/traffic`,{params})).data;}
export type TrafficFilters = { from: string; to: string; search: string; eventType: string; transport: string };
export async function exportTraffic(id: number, params: TrafficFilters) {
  return (await api.get<TrafficRow[]>(`${base(id)}/traffic/export`, { params })).data;
}
export async function deleteTraffic(id: number, data: TrafficFilters & { imeiConfirmation: string }) {
  return (await api.delete<{ deletedRows: number }>(`${base(id)}/traffic`, { data })).data;
}
export async function getPackets(id:number,params:Record<string,string|number>){return(await api.get<Page<PacketRow>>(`${base(id)}/packets`,{params})).data;}
export async function getPacketSummary(id:number,from:string,to:string){return(await api.get<PacketSummary>(`${base(id)}/packets/summary`,{params:{from,to}})).data;}
export async function getPacketDetail(id:number,packetId:number){return(await api.get<PacketDetail>(`${base(id)}/packets/${packetId}`)).data;}
