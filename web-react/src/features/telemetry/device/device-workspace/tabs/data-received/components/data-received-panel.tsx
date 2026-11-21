import { useEffect, useState } from "react";

import { StatusIndicator } from "@/components/ui/status-indicator";
import type { WorkspaceDataParameter, WorkspaceTelemetry } from "../../telemetry/types/device-workspace-telemetry";
import { formatTelemetryParameter as formatParameter, formatTelemetryProtocol as formatProtocol, formatTelemetryDate as formatDate } from "../../telemetry/utils/telemetry-value";
import { EyeBeaconPanel, BleReceivedTable } from "./eyebeacon-panel";

export function DataReceivedPanel({data,online,live,refreshToken}:{data:WorkspaceTelemetry;online:boolean;live:boolean;refreshToken:number}){
 const [activeGroup,setActiveGroup]=useState("ALL");
 const groups=Array.from(new Set((data.parameterGroups||[]).map(parameterGroupKey)));
 const tabOrder=["Permanent I/O","FMS","EV FMS","Tachograph data","Manual CAN","__EYEBEACON__","__EYESENSOR__","BLE"];
 const tabRank=(group:string)=>{const index=tabOrder.indexOf(parameterGroupTabLabel(group));return index<0?tabOrder.length:index;};
 const receivedGroups=[...groups,"__EYEBEACON__","__EYESENSOR__"];
 const isFmx125=/\bFM[BC]125\b/i.test(data.device.model);
 const orderedGroups=isFmx125?receivedGroups:receivedGroups.sort((left,right)=>tabRank(left)-tabRank(right));
 useEffect(()=>{if(activeGroup!=="ALL"&&activeGroup!=="__EYEBEACON__"&&activeGroup!=="__EYESENSOR__"&&!groups.includes(activeGroup))setActiveGroup("ALL");},[activeGroup,groups]);
 const allParameters=orderedDataParameters(data.dataReceived).filter(parameter=>!["548","10500",...(isFmx125?["385"]:[])].includes(String(parameter.parameterId)));
 const parameters=activeGroup==="ALL"?allParameters:allParameters.filter(parameter=>parameterGroupKey(parameter.category||"")===activeGroup);
 return <section className="dw-panel dw-data-panel">
  <header><h2>Data Received</h2><div><StatusIndicator status={online?"LIVE":"OFFLINE"}/>{data.packet?<><span>Packet #{data.packet.sequence??data.packet.id}</span><i/><span>Received {formatDate(data.packet.receivedAt)}</span></>:<span>Waiting for first packet</span>}</div></header>
  <nav className="dw-data-group-tabs" aria-label="Data received parameter groups">
   <button type="button" className={activeGroup==="ALL"?"active":""} aria-pressed={activeGroup==="ALL"} onClick={()=>setActiveGroup("ALL")}>ALL Data</button>
   {orderedGroups.map(group=><button type="button" key={group} className={activeGroup===group?"active":""} aria-pressed={activeGroup===group} onClick={()=>setActiveGroup(group)}>{group==="__EYEBEACON__"?"EyeBeacon":group==="__EYESENSOR__"?"EyeSensor":parameterGroupTabLabel(group)}</button>)}
  </nav>
   {(activeGroup==="__EYEBEACON__"||activeGroup==="__EYESENSOR__")?<EyeBeaconPanel assetType={activeGroup==="__EYESENSOR__"?"EyeSensor":"EyeBeacon"} key={data.device.id} deviceId={data.device.id} live={live} refreshToken={refreshToken}/>:<div className="dw-data-scroll">
   {activeGroup==="ALL"?<><TimestampCard label="Server Timestamp" value={data.packet?.receivedAt}/><TimestampCard label="Device Timestamp" value={data.position.deviceTime}/><article className="dw-data-card dw-data-source-card"><span>Data Source</span><strong>{formatChannel(data.connection.channel)}</strong><small><b>{formatProtocol(data.connection.protocol)}</b><br/>IMEI {data.device.imei}</small></article></>:null}
   {parameters.map((parameter,index)=><article className="dw-data-card" key={`${parameter.fieldCode}-${parameter.parameterId||index}`}><span>{parameter.label}</span><strong>{formatParameter(parameter)}</strong>{parameter.parameterId?<small>AVL ID<br/><b>{parameter.parameterId}</b></small>:null}</article>)}
   {!parameters.length?<div className="dw-empty-card">{activeGroup==="ALL"?"No packet data received for this IMEI yet.":"Data not received"}</div>:null}
   </div>}
   {(activeGroup==="ALL" || parameterGroupTabLabel(activeGroup)==="BLE")?<BleReceivedTable deviceId={data.device.id} live={live} refreshToken={refreshToken}/>:null}
 </section>;
}

function TimestampCard({label,value}:{label:string;value?:string|null}){return <article className="dw-data-card dw-data-time-card"><span>{label}</span><strong>{formatDate(value)}</strong><small>{label==="Server Timestamp"?"Received by ALELS server":"Recorded inside device packet"}</small></article>;}

// These catalog aliases share one tab, including parameters from both source categories.
function parameterGroupKey(group:string){return /^EV FMS(?: elements)?$/i.test(group.trim())?"EV FMS":group;}
function parameterGroupTabLabel(group:string){if(group==="Permanent I/O elements")return"Permanent I/O";if(group==="Eventual I/O elements")return"Event I/O";return group.replace(/ elements$/i,"");}
function formatChannel(value?:string|null){if(!value)return"UNKNOWN";return value.toUpperCase()==="WIFI"?"Wi-Fi":value.toUpperCase();}
function orderedDataParameters(parameters:WorkspaceDataParameter[]){return parameters.map((parameter,index)=>({parameter,index})).sort((left,right)=>parameterGroup(left.parameter)-parameterGroup(right.parameter)||parameterRank(left.parameter)-parameterRank(right.parameter)||left.index-right.index).map(item=>item.parameter);}
function parameterText(parameter:WorkspaceDataParameter){return `${parameter.category||""} ${parameter.fieldCode||""} ${parameter.label||""}`.toUpperCase();}
function parameterGroup(parameter:WorkspaceDataParameter){const text=parameterText(parameter);if(/GPS|GNSS|LATITUDE|LONGITUDE|ALTITUDE|SATELLITE|HDOP|PDOP/.test(text))return 0;if(/GSM|SIGNAL|RSSI|OPERATOR|CELL|\bLAC\b/.test(text))return 1;return 2;}
function parameterRank(parameter:WorkspaceDataParameter){const text=parameterText(parameter),group=parameterGroup(parameter);if(group===0){if(text.includes("LATITUDE"))return 0;if(text.includes("LONGITUDE"))return 1;if(text.includes("ALTITUDE"))return 2;if(/ANGLE|HEADING/.test(text))return 3;if(text.includes("SPEED"))return 4;if(text.includes("SATELLITE"))return 5;if(text.includes("HDOP"))return 6;if(text.includes("PDOP"))return 7;return 20;}if(group===1){if(/SIGNAL|RSSI/.test(text))return 0;if(text.includes("OPERATOR"))return 1;if(text.includes("CELL"))return 2;if(/AREA|\bLAC\b/.test(text))return 3;return 20;}const id=Number(parameter.parameterId);return Number.isFinite(id)?100+id:50;}
