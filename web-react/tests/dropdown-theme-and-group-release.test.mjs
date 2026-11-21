import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { createRequire } from "node:module";
import { pathToFileURL } from "node:url";
import test from "node:test";
import ts from "typescript";
import React from "react";
import { renderToStaticMarkup } from "react-dom/server";

const require=createRequire(import.meta.url);
const url=source=>`data:text/javascript;base64,${Buffer.from(source).toString("base64")}`;
const transpile=source=>ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.ESNext,target:ts.ScriptTarget.ES2020,jsx:ts.JsxEmit.ReactJSX}}).outputText;
const ui=url('export const Button="button",Input="input",OrganizationTableCard="section";export const PageHeader=()=>null,SearchableSelect=()=>null,DataTable=()=>null;');
const hooks=url('let index=0;export function reset(){index=0}export function useState(value){return [index++===0&&!value?"NEW GROUP":value,()=>{}]}export function useMemo(fn){return fn()}');
function imports(source){return source.replace(/"@\/[^\"]+"/g,JSON.stringify(ui))
 .replaceAll('"lucide-react"',JSON.stringify(pathToFileURL(require.resolve("lucide-react")).href))
 .replaceAll('"react/jsx-runtime"',JSON.stringify(pathToFileURL(require.resolve("react/jsx-runtime")).href));}

const company=await readFile(new URL("../src/features/organization/pages/company-list-page.tsx",import.meta.url),"utf8");
const ast=ts.createSourceFile("company.tsx",company,ts.ScriptTarget.Latest,true,ts.ScriptKind.TSX);
const picker=ast.statements.find(node=>ts.isFunctionDeclaration(node)&&node.name?.text==="SearchablePicker").getText(ast);
const pickerModule=await import(url(imports(transpile('import {Button,Input} from "@/ui";import {ChevronDown} from "lucide-react";const useState=value=>[value===false?true:value,()=>{}];export '+picker))));

test("company type/parent/country picker uses theme surfaces and readable option colors",()=>{
 const html=renderToStaticMarkup(React.createElement(pickerModule.SearchablePicker,{value:"Rent",placeholder:"Search type...",options:[{label:"Plantation"},{label:"Marine"}],onSelect(){}}));
 assert.match(html,/Plantation/);assert.match(html,/Marine/);
 assert.match(html,/bg-popover/);assert.match(html,/text-popover-foreground/);assert.match(html,/hover:bg-muted/);
 assert.doesNotMatch(html,/#0b1220|hover:bg-white/);
});

test("profile submenu uses the same paired theme colors instead of a fixed dark surface",async()=>{
 const source=await readFile(new URL("../src/layouts/app-layout.tsx",import.meta.url),"utf8");
 const panel=source.slice(source.indexOf("{profileOpen ? ("),source.indexOf(") : null}",source.indexOf("{profileOpen ? (")));
 assert.ok(panel.includes("bg-[hsl(var(--popover))] text-[hsl(var(--popover-foreground))]"));
 assert.ok(panel.includes("data-ui-profile-menu"));
 assert.equal((panel.match(/data-ui-button className="alels-profile-action/g)||[]).length,2);
 assert.equal((panel.match(/text-sm text-\[#ffffff\]/g)||[]).length,2);
 assert.doesNotMatch(panel,/#0b1220|hover:bg-white/);
 const layout=await readFile(new URL("../src/styles/layout.css",import.meta.url),"utf8");
 assert.ok(layout.includes(":not([data-ui-profile-menu], [data-ui-profile-menu] *)"));
 assert.match(layout,/\.legacy-topbar \.alels-profile-action\s*\{[^}]*background-color: var\(--alels-shell-bg-color\);[^}]*background-image: var\(--alels-shell-bg-image\);/);
});

test("popover foreground/background tokens maintain readable contrast in light and dark themes",async()=>{
 const css=await readFile(new URL("../src/styles/theme.css",import.meta.url),"utf8");
 function luminance(token){const [h,s,l]=token.split(/\s+/).map(x=>parseFloat(x));const a=s/100*Math.min(l/100,1-l/100);const f=n=>{const k=(n+h/30)%12;const v=l/100-a*Math.max(-1,Math.min(k-3,9-k,1));return v<=0.04045?v/12.92:((v+0.055)/1.055)**2.4};return .2126*f(0)+.7152*f(8)+.0722*f(4)}
 for(const mode of ["light","dark"]){
  const body=css.match(new RegExp(`\\.theme-${mode} \\{([^}]+)`))[1];
  const bg=luminance(body.match(/--popover:\s*([^;]+)/)[1]);const fg=luminance(body.match(/--popover-foreground:\s*([^;]+)/)[1]);
  assert.ok((Math.max(bg,fg)+.05)/(Math.min(bg,fg)+.05)>=4.5,mode);
 }
});

const groupSource=await readFile(new URL("../src/features/telemetry/group/components/group-form.tsx",import.meta.url),"utf8");
const groupJS=imports(transpile(groupSource)).replaceAll('"react"',JSON.stringify(hooks));
const {GroupForm}=await import(url(groupJS));
const {reset}=await import(hooks);
function find(element,predicate){if(!React.isValidElement(element))return undefined;if(predicate(element))return element;for(const child of React.Children.toArray(element.props.children)){const result=find(child,predicate);if(result)return result;}}
function form(group,saving=false){reset();const saved=[];const tree=GroupForm({group,devices:[],saving,onCancel(){},onSave:v=>saved.push(v)});return {saved,form:find(tree,e=>e.type==="form"),save:find(tree,e=>e.type==="button"&&e.props.type==="submit")};}

test("existing telemetry group can release its last device and save an empty membership",()=>{
 const result=form({id:9,companyId:21,company:"KAISER",groupName:"BBBBB",deviceIds:[]});
 assert.equal(result.save.props.disabled,false);
 result.form.props.onSubmit({preventDefault(){}});
 assert.deepEqual(result.saved,[{groupName:"BBBBB",description:"",deviceIds:[]}]);
});

test("creating an empty telemetry group remains blocked and saving still disables submit",()=>{
 const empty=form(undefined);assert.equal(empty.save.props.disabled,true);empty.form.props.onSubmit({preventDefault(){}});assert.equal(empty.saved.length,0);
 const busy=form({id:9,companyId:21,groupName:"BBBBB",deviceIds:[]},true);assert.equal(busy.save.props.disabled,true);
});
