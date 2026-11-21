import { convertTelemetryNumeric } from "./telemetry-units";
export { convertTelemetryNumeric } from "./telemetry-units";
import type { WorkspaceDataParameter } from "../types/device-workspace-telemetry";

export function formatTelemetryParameter(parameter:WorkspaceDataParameter,targetUnit?:string|null){if(parameter.booleanValue!=null)return parameter.booleanValue?"ON":"OFF";if(parameter.numericValue!=null){const value=convertTelemetryNumeric(parameter.numericValue,parameter.unit,targetUnit);if(value==null)return "—";return `${Number(value.toPrecision(12))}${targetUnit||parameter.unit?` ${targetUnit||parameter.unit}`:""}`;}const value=parameter.value??"–";return `${value}${parameter.unit?` ${parameter.unit}`:""}`;}


export function formatTelemetryProtocol(value?:string|null){if(!value)return"–";return value.replace("TELTONIKA_","").replace("CODEC8E","Codec 8E").replace("CODEC8","Codec 8").replace(/_/g," ");}
export function formatTelemetryDate(value?:string|null){if(!value)return"–";const date=new Date(value);return Number.isNaN(date.getTime())?value:new Intl.DateTimeFormat("en-GB",{timeZone:"Asia/Jakarta",day:"2-digit",month:"short",year:"numeric",hour:"2-digit",minute:"2-digit",second:"2-digit",hour12:false}).format(date)+" WIB";}
