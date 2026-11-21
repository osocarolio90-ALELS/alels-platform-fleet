import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { createRequire } from "node:module";
import { pathToFileURL } from "node:url";
import test from "node:test";
import ts from "typescript";
import React from "react";
import { renderToStaticMarkup } from "react-dom/server";

const require=createRequire(import.meta.url);
const dataUrl=source=>`data:text/javascript;base64,${Buffer.from(source).toString("base64")}`;
const source=await readFile(new URL("../src/features/telemetry/device/device-workspace/tabs/data-received/components/data-received-panel.tsx",import.meta.url),"utf8");
const transpile=source=>ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2020,jsx:ts.JsxEmit.ReactJSX}}).outputText;
const stub=dataUrl('export const StatusIndicator=()=>null;export const EyeBeaconPanel=()=>null;export const BleReceivedTable=()=>null;export const formatTelemetryParameter=p=>p.value;export const formatTelemetryProtocol=v=>v;export const formatTelemetryDate=v=>v;');
const js=transpile(source).replace(/"(?:@\/components\/ui\/status-indicator|\.\/eyebeacon-panel|\.\.\/\.\.\/telemetry\/utils\/telemetry-value)"/g,JSON.stringify(stub))
  .replaceAll('"react"',JSON.stringify(pathToFileURL(require.resolve("react")).href))
  .replaceAll('"react/jsx-runtime"',JSON.stringify(pathToFileURL(require.resolve("react/jsx-runtime")).href));
const {DataReceivedPanel}=await import(dataUrl(js));
const groups=["Permanent I/O elements","Eventual I/O elements","OBD elements","OBD OEM elements","BLE Sensors I/O elements","CAN adapters elements"];
const render=model=>renderToStaticMarkup(React.createElement(DataReceivedPanel,{data:{device:{id:1,imei:"TEST",model},parameterGroups:groups,
  dataReceived:[{fieldCode:"io.385",parameterId:"385",label:"Source IO 385",value:"RAW385",category:"Permanent I/O elements"}],position:{},connection:{}},online:false,live:false,refreshToken:0}));

test("FMC125/FMB125 tabs follow the six official sections and retain both EYE tabs while offline",()=>{
  for(const model of ["FMC125","FMB125"]){
    const html=render(model);
    const labels=[...html.matchAll(/<button[^>]*>(.*?)<\/button>/g)].map(m=>m[1]);
    assert.deepEqual(labels,["ALL Data","Permanent I/O","Event I/O","OBD","OBD OEM","BLE Sensors I/O","CAN adapters","EyeBeacon","EyeSensor"]);
    assert.doesNotMatch(html,/RAW385/);
  }
});

test("FMC650 manual CAN IO 385 is still shown as general data",()=>{
  assert.match(render("FMC650"),/RAW385/);
});
