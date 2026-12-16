import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Activity, ArrowLeftRight, BatteryCharging, CircleParking, Fuel, Gauge, Maximize, Minimize2, Minus, Plus, UserRound } from "lucide-react";
import { useEffect, useRef, useState } from "react";

import { StatusIndicator } from "@/components/ui/status-indicator";
import { Button } from "@/components/ui/button";
import { SearchableSelect } from "@/components/ui/searchable-select";
import { isAxiosError } from "axios";
import { normalizeRole } from "@/lib/role-access";
import { useAuthStore } from "@/stores/auth-store";
import { getSwitchOptions, getSwitchPreview, switchWorkspaceAsset, type AssignmentSwitchPreview, type SwitchAsset } from "@/features/telemetry/assignment/api/assignment-api";
import { getDriverPhoto } from "@/features/asset-register/api/driver-register-api";
import { getDeviceWorkspaceEvents, getDeviceWorkspaceHistoricalRoutes } from "../api/device-workspace-telemetry-api";
import { InstrumentGauge } from "../components/instrument-gauge";
import { hasValidPosition, TelemetryMap } from "../components/telemetry-map";
import { useDevicePresence } from "../hooks/use-device-presence";
import { vehicleMapPosition } from "../utils/vehicle-map-position";
import { useWorkspaceTelemetry } from "../hooks/use-workspace-telemetry";
import { formatTelemetryParameter as formatParameter, convertTelemetryNumeric as convertNumeric, formatTelemetryProtocol as formatProtocol, formatTelemetryDate as formatDate } from "../utils/telemetry-value";
import { completeBottomInstruments, resolveBottomInstrument } from "../utils/bottom-instruments";
import type { InstrumentMapping, WorkspaceDataParameter, WorkspaceEvent, WorkspaceTelemetry } from "../types/device-workspace-telemetry";

type Props={deviceId:number;live:boolean;refreshToken:number;clusterRef:React.RefObject<HTMLDivElement>};

function AssignmentSwitch({ deviceId, imei, asset }: { deviceId: number; imei: string; asset: SwitchAsset }) {
  const user = useAuthStore(state => state.user);
  const queryClient = useQueryClient();
  const dialog = useRef<HTMLDialogElement>(null);
  const [open, setOpen] = useState(false);
  const [selection, setSelection] = useState("");
  const label = asset === "DRIVER" ? "Driver" : "Vehicle";
  const scope = ["workspace-assignment", user?.id, user?.companyId, user?.role, deviceId, asset];
  const options = useQuery({
    queryKey: [...scope, "options"], enabled: open, gcTime: 0,
    queryFn: ({ signal }) => getSwitchOptions(deviceId, asset, signal),
  });
  const preview = useQuery({
    queryKey: [...scope, "preview", selection], enabled: open && !!selection, retry: false, gcTime: 0,
    queryFn: ({ signal }) => getSwitchPreview(deviceId, asset, Number(selection), signal),
  });
  const mutation = useMutation({
    mutationFn: (expected: AssignmentSwitchPreview) => switchWorkspaceAsset(deviceId, asset, Number(selection), expected),
    onSuccess: async () => {
      dialog.current?.close();
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ["device-workspace"] }),
        queryClient.invalidateQueries({ queryKey: ["telemetry-devices"] }),
        queryClient.invalidateQueries({ queryKey: ["workspace-assignment"] }),
      ]);
    },
  });
  if (!normalizeRole(user?.role)) return null;
  const chosen = options.data?.find(option => String(option.id) === selection);
  const sourceImeis = [...new Set(preview.data?.bindings.filter(binding =>
    binding.assetId === Number(selection) && binding.deviceId !== deviceId && binding.imei).map(binding => binding.imei))];
  const replacesTarget = preview.data?.bindings.some(binding =>
    binding.deviceId === deviceId && binding.assetId !== Number(selection));
  const error = mutation.error ?? preview.error ?? options.error;
  const message = isAxiosError(error) ? error.response?.data?.message || error.message : errorMessage(error);
  return <>
    <Button type="button" size="icon" variant="outline" aria-label={`Switch ${label.toLowerCase()}`} title={`Switch ${label}`}
      onClick={() => {
        setSelection("");
        mutation.reset();
        dialog.current?.showModal();
        setOpen(true);
      }}><ArrowLeftRight className="h-4 w-4" aria-hidden="true"/></Button>
    <dialog ref={dialog} className="dw-trip-delete-dialog dw-assignment-dialog" aria-label={`Switch ${label}`}
      onCancel={event => { if (mutation.isPending) event.preventDefault(); }}
      onClose={() => { setOpen(false); setSelection(""); }}>
      <header><h2>Switch {label} · IMEI {imei}</h2></header>
      <div className="dw-assignment-body">
        <SearchableSelect label={label} value={selection}
          onChange={value => { setSelection(value); mutation.reset(); }}
          disabled={options.isLoading || mutation.isPending}
          options={(options.data ?? []).map(option => ({ value: String(option.id), label: option.label,
            extra: [option.code, option.companyName].filter(Boolean).join(" · ") }))}
          placeholder={options.isLoading ? "Memuat aset…" : "Pilih aset"}/>
        {options.isSuccess && !options.data.length && <p>Tidak ada aset yang tersedia dalam cakupan akun ini.</p>}
        {preview.isFetching && <p role="status">Memeriksa assignment aktif…</p>}
        {chosen && preview.data && <div>
          {sourceImeis.length > 0 && <p><strong>{chosen.label}</strong> masih ditugaskan pada IMEI {sourceImeis.join(", ")}. Jika setuju, penugasan tersebut akan dilepas.</p>}
          {replacesTarget && <p>Penugasan {label.toLowerCase()} saat ini pada IMEI {imei} akan diganti.</p>}
          <p>Setujui penugasan <strong>{chosen.label}</strong> ke IMEI <strong>{imei}</strong>?</p>
        </div>}
        {error && <p role="alert">{message}</p>}
        {mutation.isError && selection && <Button type="button" variant="outline"
          onClick={() => { mutation.reset(); void preview.refetch(); }}>Periksa ulang</Button>}
      </div>
      <footer>
        <Button type="button" variant="outline" disabled={mutation.isPending} onClick={() => dialog.current?.close()}>Cancel</Button>
        <Button type="button" disabled={!chosen || !preview.data || preview.isFetching || !!error || mutation.isPending}
          onClick={() => { if (preview.data) mutation.mutate(preview.data); }}>{mutation.isPending ? "Menyimpan…" : "Agree"}</Button>
      </footer>
    </dialog>
  </>;
}

export function TelemetryWorkspaceTab({deviceId,live,refreshToken,clusterRef}:Props){
 const [mapMode,setMapMode]=useState<"2d"|"3d">("2d"),[zoom,setZoom]=useState(15),[fullscreen,setFullscreen]=useState(false);
 const [mapFollow,setMapFollow]=useState(true);
 const validDeviceId=Number.isSafeInteger(deviceId)&&deviceId>0;
 const query=useWorkspaceTelemetry(deviceId,live);
 const online=useDevicePresence(query.data);
 const historyRoutes=useQuery({queryKey:["device-workspace","telemetry-history-routes",deviceId],queryFn:()=>getDeviceWorkspaceHistoricalRoutes(deviceId),enabled:validDeviceId,staleTime:300_000,refetchOnWindowFocus:false});
 const events=useInfiniteQuery({queryKey:["device-workspace","events",deviceId],queryFn:({pageParam})=>getDeviceWorkspaceEvents(deviceId,pageParam,50),enabled:validDeviceId,initialPageParam:null as number|null,getNextPageParam:last=>last.hasMore?last.nextBeforeId:undefined,refetchInterval:live?5_000:false,refetchOnMount:"always",retry:2});
 useEffect(()=>{if(refreshToken>0){void query.refetch();void historyRoutes.refetch();void events.refetch();}},[refreshToken]);
 useEffect(()=>{setMapFollow(true);},[deviceId]);
 useEffect(()=>{const update=()=>setFullscreen(document.fullscreenElement===clusterRef.current);document.addEventListener("fullscreenchange",update);return()=>document.removeEventListener("fullscreenchange",update);},[clusterRef]);
 if(query.isLoading)return <WorkspaceState title="Loading device workspace..."/>;
 if(!query.data)return <WorkspaceState title="Workspace cannot be loaded" message={errorMessage(query.error)}/>;
 const data=query.data;
 const instrumentData=data.instrumentData??data.dataReceived;
 const markerPosition=vehicleMapPosition(data.position,data.track||[]);
 const rpmMapping=data.configuration.instruments.find(item=>item.slot.toUpperCase()==="RPM");
 const speedMapping=data.configuration.instruments.find(item=>item.slot.toUpperCase()==="SPEED");
 const rpm=resolveNumeric(data,rpmMapping,["engine_rpm","rpm"]);
 const speedUnit=speedMapping?.unit||"km/h";
 const mappedSpeed=resolveNumeric(data,speedMapping,["gps.speed","gnss_speed","speed"]);
 const speed=speedMapping?mappedSpeed:convertNumeric(data.position.speed,"km/h",speedUnit);
 const changeZoom=(step:number)=>{setZoom(value=>Math.max(3,Math.min(22,value+step)));};
 const toggleFullscreen=async()=>{const target=clusterRef.current;if(!target||!document.fullscreenEnabled)return;try{if(document.fullscreenElement===target)await document.exitFullscreen();else await target.requestFullscreen();}catch(error){console.warn("Device workspace fullscreen request failed",error);}};
 const eventRows=uniqueEvents(events.data?.pages.flatMap(page=>page.events)||[]);
 return <div className="dw-telemetry-layout">
  <div className="dw-left-column">
   <section ref={clusterRef} className="dw-cluster" data-cluster-theme="dark">
     <TelemetryMap latitude={markerPosition?.latitude} longitude={markerPosition?.longitude} angle={markerPosition?.angle} vehicleType={data.vehicle.type} track={data.track||[]} routeOverlays={historyRoutes.data?.routes||[]} threeDimensional={mapMode==="3d"} zoom={zoom} routeColor="#1d4ed8" follow={mapFollow} onUserViewChange={()=>setMapFollow(false)}/>
    <div className="dw-cluster-toolbar">
      <div className="dw-map-actions"><ModeButton active={mapMode==="2d"} onClick={()=>setMapMode("2d")}>2D</ModeButton><ModeButton active={mapMode==="3d"} onClick={()=>setMapMode("3d")}>3D</ModeButton><Button size="icon" variant="outline" title={fullscreen?"Exit fullscreen":"Fullscreen cluster"} aria-pressed={fullscreen} disabled={!document.fullscreenEnabled} onClick={()=>void toggleFullscreen()}>{fullscreen?<Minimize2 className="h-4 w-4"/>:<Maximize className="h-4 w-4"/>}</Button><Button size="icon" variant="outline" title="Zoom in" disabled={zoom>=22} onClick={()=>changeZoom(1)}><Plus className="h-4 w-4"/></Button><Button size="icon" variant="outline" title="Zoom out" disabled={zoom<=3} onClick={()=>changeZoom(-1)}><Minus className="h-4 w-4"/></Button></div>
     <div className="dw-connectivity"><ConnectionStat label="Signal Strength" value={data.connection.signalStrength==null?"– / 5":`${data.connection.signalStrength} / 5`} bars={data.connection.signalStrength}/><ConnectionStat label="Vehicle Status" value={data.vehicleStatus||"UNKNOWN"} blue/><ConnectionStat label="Satellites Used" value={String(data.connection.satellitesUsed??"–")}/><ConnectionStat label="GNSS Status" value={data.connection.gnssStatus} blue/><ConnectionStat label="Connection" value={data.connection.channel||data.connection.tcpStatus} blue/><ConnectionStat label="Protocol" value={formatProtocol(data.connection.protocol)} blue/></div>
    </div>
    <div className="dw-instrument-stage"><InstrumentGauge edgeAligned label="RPM" value={rpm} unit="rpm" max={6000} major={[0,1,2,3,4,5,6]}/><div className="dw-map-center-label">{hasValidPosition(markerPosition?.latitude,markerPosition?.longitude)?<><strong>{markerPosition!.latitude.toFixed(5)}, {markerPosition!.longitude.toFixed(5)}</strong><span>{online&&!markerPosition?.historical?"Live vehicle position":"Last known vehicle position"}</span></>:<span>Waiting for valid GPS location</span>}</div><InstrumentGauge edgeAligned label="SPEED" value={speed} unit={speedUnit} max={speedUnit==="mph"?100:160} major={speedUnit==="mph"?[0,20,40,60,80,100]:[0,20,40,60,80,100,120,140,160]}/></div>
    <div className="dw-bottom-instruments">{completeBottomInstruments(data.configuration.bottomItems).map(item=><BottomInstrument key={item.slot} item={item} parameter={resolveBottomInstrument(instrumentData,item)}/>)}</div>
   </section>
  </div>
  <aside className="dw-right-column"><DriverPanel data={data} deviceId={deviceId}/><VehiclePanel data={data} deviceId={deviceId}/><RecentEventsPanel events={eventRows} error={events.isError} hasMore={Boolean(events.hasNextPage)} loading={events.isFetchingNextPage} onMore={()=>void events.fetchNextPage()}/></aside>
 </div>;
}

function DriverPanel({data,deviceId}:{data:WorkspaceTelemetry;deviceId:number}){const photo=useSecurePhoto(data.driver.photoUrl);return <section className="dw-panel dw-info-panel"><div className="dw-assignment-heading"><h2>Driver Information</h2><AssignmentSwitch deviceId={deviceId} imei={data.device.imei} asset="DRIVER"/></div>{!data.driver.paired?<NotPairing label="Driver"/>:<div className="dw-driver-content"><div className="dw-driver-photo">{photo?<img src={photo} alt={data.driver.driverName||"Driver"}/>:<UserRound/>}</div><dl>{infoRows([["Driver Name",data.driver.driverName],["Driver ID",data.driver.driverId],["Employee ID",data.driver.employeeId],["License Number",data.driver.licenseNumber],["License Type",data.driver.licenseType],["Country",data.driver.country],["Phone Number",data.driver.phoneNumber],["RFID / iButton",data.driver.rfidIbutton]])}</dl></div>}</section>;}
function VehiclePanel({data,deviceId}:{data:WorkspaceTelemetry;deviceId:number}){return <section className="dw-panel dw-info-panel"><div className="dw-assignment-heading"><h2>Vehicle Information</h2><AssignmentSwitch deviceId={deviceId} imei={data.device.imei} asset="VEHICLE"/></div>{!data.vehicle.paired?<NotPairing label="Vehicle"/>:<dl className="dw-vehicle-info">{infoRows([["Vehicle Name",data.vehicle.vehicleName],["Vehicle Code",data.vehicle.vehicleCode],["Plate Number",data.vehicle.plateNumber],["Type",data.vehicle.type],["Brand",data.vehicle.brand],["Model",data.vehicle.model],["Year",data.vehicle.year],["Energy",data.vehicle.energy],["Ownership",data.vehicle.ownership],["Tank Capacity",data.vehicle.capacity],["Country",data.vehicle.country]])}</dl>}</section>;}
function RecentEventsPanel({events,error,hasMore,loading,onMore}:{events:WorkspaceEvent[];error:boolean;hasMore:boolean;loading:boolean;onMore:()=>void}){return <section className="dw-panel dw-events-panel"><h2>Recent Events</h2><div className="dw-events-scroll">{events.map((event,index)=><article key={`${event.id}-${index}`}><time>{formatDate(event.occurredAt)}</time><div><strong>{event.title}</strong><span>{event.message}</span></div><Status value={event.severity}/></article>)}{error?<div className="dw-not-pairing">Recent events could not be loaded. Please refresh.</div>:!events.length?<div className="dw-not-pairing">No event received for this IMEI.</div>:null}{hasMore?<Button type="button" variant="ghost" disabled={loading} onClick={onMore}>{loading?"Loading...":"Load previous events"}</Button>:null}</div></section>;}

function BottomInstrument({item,parameter}:{item:InstrumentMapping;parameter?:WorkspaceDataParameter}){const Icon=iconFor(item.icon);return <article><Icon/><div><small>{parameter?.label||item.label||"Waiting for data"}</small><strong>{parameter?formatParameter(parameter,item.unit):"–"}</strong></div></article>;}
function ConnectionStat({label,value,blue,bars}:{label:string;value:string;blue?:boolean;bars?:number|null}){return <div className="dw-connection-stat">{bars!=null?<span className="dw-signal-bars">{[1,2,3,4,5].map(level=><i key={level} className={level<=bars?"active":""}/>)}</span>:null}<span><small>{label}</small><strong data-preserve-tone={blue?"info":undefined} className={blue?"dw-blue-status":""}>{value}</strong></span></div>;}
function ModeButton({active,onClick,children}:{active:boolean;onClick:()=>void;children:React.ReactNode}){return <Button variant={active?"default":"outline"} aria-pressed={active} onClick={onClick}>{children}</Button>;}
function NotPairing({label}:{label:string}){return <div className="dw-not-pairing"><strong>NOT PAIRING</strong><span>{label} has not been assigned to this device.</span></div>;}
function Status({value}:{value?:string|null}){return <StatusIndicator status={value||"UNKNOWN"}/>;}
function WorkspaceState({title,message}:{title:string;message?:string}){return <div className="dw-state"><Gauge/><h2>{title}</h2>{message?<p>{message}</p>:null}</div>;}

function resolveParameter(data:WorkspaceTelemetry,mapping?:InstrumentMapping){
 if(!mapping)return undefined;
 const parameters=data.instrumentData??data.dataReceived;
 return resolveBottomInstrument(parameters,mapping)||resolveBottomInstrument(parameters,{slot:mapping.slot,primaryFieldCode:mapping.fallbackFieldCode,primaryParameterId:mapping.fallbackParameterId});
}
function resolveNumeric(data:WorkspaceTelemetry,mapping:InstrumentMapping|undefined,aliases:string[]){const mapped=resolveParameter(data,mapping);if(mapped?.numericValue!=null)return convertNumeric(mapped.numericValue,mapped.unit,mapping?.unit)??undefined;if(mapping)return undefined;const normalizedAliases=aliases.map(value=>value.toLowerCase());return (data.instrumentData??data.dataReceived).find(item=>normalizedAliases.some(alias=>item.fieldCode.toLowerCase().includes(alias)))?.numericValue;}
function errorMessage(error:unknown){return error instanceof Error?error.message:"Please retry or verify access to this IMEI.";}
function uniqueEvents(rows:WorkspaceEvent[]){const ids=new Set<number>();return rows.filter(row=>!ids.has(row.id)&&Boolean(ids.add(row.id)));}
function infoRows(rows:[string,string|number|null|undefined][]) {return rows.map(([label,value])=><><dt key={`${label}-label`}>{label}</dt><dd key={`${label}-value`}>{value??"–"}</dd></>);}
function iconFor(value?:string|null){if(value==="fuel")return Fuel;if(value==="battery")return BatteryCharging;if(value==="brake")return CircleParking;if(value==="odometer")return Gauge;return Activity;}
function useSecurePhoto(url?:string|null){const [source,setSource]=useState<string|null>(null),previous=useRef<string|null>(null);useEffect(()=>{if(!url){setSource(null);return;}let active=true;void getDriverPhoto(url).then(blob=>{if(!active)return;const objectUrl=URL.createObjectURL(blob);if(previous.current)URL.revokeObjectURL(previous.current);previous.current=objectUrl;setSource(objectUrl);}).catch(()=>setSource(null));return()=>{active=false;};},[url]);useEffect(()=>()=>{if(previous.current)URL.revokeObjectURL(previous.current);},[]);return source;}
