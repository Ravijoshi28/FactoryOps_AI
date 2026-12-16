"use client";

import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { AlertCircle, Activity, Clock3, RefreshCw, Thermometer, Vibrate } from "lucide-react";
import { CartesianGrid, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { format, subHours, subDays } from "date-fns";
import { useMachines } from "@/features/machines/use-machines";
import { useSensorReadings } from "@/features/machines/use-sensor-readings";
import type { MachineOperatingLimit } from "@/types/machines";
import type { SensorReading } from "@/types/monitoring";
import { getMachineMonitoringIncidents } from "@/lib/api/monitoring.api";

type Range = "24h" | "7d" | "30d" | "all";
const rangeOptions: Array<{ value: Range; label: string }> = [
  { value: "24h", label: "Last 24 hours" },
  { value: "7d", label: "Last 7 days" },
  { value: "30d", label: "Last 30 days" },
  { value: "all", label: "All loaded readings" },
];

type MetricKey = "temperature" | "vibration" | "operatingHours" | "noiseLevel";
type MetricInfo = { key: MetricKey; parameter: string; label: string; unit: string; icon: typeof Thermometer };
const metrics: MetricInfo[] = [
  { key: "temperature", parameter: "TEMPERATURE", label: "Temperature", unit: "°", icon: Thermometer },
  { key: "vibration", parameter: "VIBRATION", label: "Vibration", unit: "", icon: Vibrate },
  { key: "operatingHours", parameter: "OPERATING_HOURS", label: "Operating hours", unit: "h", icon: Clock3 },
  { key: "noiseLevel", parameter: "NOISE_LEVEL", label: "Noise level", unit: "", icon: Activity },
];

function assess(value: number | null, limit: MachineOperatingLimit | undefined) {
  if (value === null || value === undefined || !limit) return { state: "normal", text: "Within configured limits" };
  let gap: number | null = null;
  let bound: number | null = null;
  let direction: "below" | "above" | null = null;
  if (limit.minimumValue !== null && value < limit.minimumValue) { gap = limit.minimumValue - value; bound = limit.minimumValue; direction = "below"; }
  if (limit.maximumValue !== null && value > limit.maximumValue) { gap = value - limit.maximumValue; bound = limit.maximumValue; direction = "above"; }
  if (gap === null || bound === null) return { state: "normal", text: "Within configured limits" };
  const baseline = Math.max(Math.abs(bound), 1);
  const percent = gap / baseline * 100;
  return { state: percent >= 25 ? "critical" : "warning", text: direction === "below" ? `Below minimum ${limit.minimumValue}` : `Above maximum ${limit.maximumValue}` };
}

export function MonitoringPage() {
  const [selectedMachine, setSelectedMachine] = useState("");
  const [range, setRange] = useState<Range>("24h");
  const machinesQuery = useMachines(0, 100);
  const machineId = Number(selectedMachine);
  const machine = machinesQuery.data?.content.find(item => item.id === machineId);
  const readingsQuery = useSensorReadings(machineId, !!selectedMachine);
  const incidentsQuery = useQuery({ queryKey: ["machine-monitoring-incidents", machineId], queryFn: () => getMachineMonitoringIncidents(machineId), enabled: machineId > 0, refetchInterval: 30_000 });
  const filteredReadings = useMemo(() => {
    const rows = readingsQuery.data?.content ?? [];
    const cutoff = range === "24h" ? subHours(new Date(), 24) : range === "7d" ? subDays(new Date(), 7) : range === "30d" ? subDays(new Date(), 30) : null;
    return [...rows].filter(row => !cutoff || new Date(row.recordedAt) >= cutoff).reverse();
  }, [readingsQuery.data?.content, range]);
  const latest = readingsQuery.data?.content[0];
  const thresholdAlerts = machine && latest ? metrics.map(metric => {
    const limit = machine.operatingLimits.find(item => item.parameterKey.toUpperCase() === metric.parameter);
    return { metric, limit, result: assess(latest[metric.key], limit), value: latest[metric.key] };
  }).filter(item => item.result.state !== "normal") : [];

  return <div className="space-y-6">
    <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end"><div><p className="mb-2 text-[11px] text-slate-400">Workspace / Monitoring</p><h1 className="text-[22px] font-semibold tracking-tight text-slate-900">Machine monitoring</h1><p className="mt-1 text-xs text-slate-500">Sensor history and operating-limit status for your equipment.</p></div><div className="flex items-center gap-2 self-start rounded-md border border-blue-100 bg-blue-50 px-3 py-2 text-[10px] font-medium text-blue-800 sm:self-auto"><span className="h-1.5 w-1.5 animate-pulse rounded-full bg-blue-600"/>Refreshes every 30 seconds</div></div>
    {machinesQuery.isError && <ErrorBanner message="Could not load machines. Check your connection and try again." retry={()=>void machinesQuery.refetch()}/>}
    <section className="flex flex-col gap-3 rounded-lg border border-slate-200 bg-white p-4 sm:flex-row sm:items-end"><div className="w-full sm:max-w-sm"><label htmlFor="machine" className="mb-1.5 block text-[11px] font-medium text-slate-600">Machine</label><select id="machine" value={selectedMachine} onChange={event=>setSelectedMachine(event.target.value)} disabled={machinesQuery.isLoading} className="h-10 w-full rounded-md border border-slate-200 bg-white px-3 text-xs text-slate-700 outline-none focus:border-amber-500"><option value="">Select a machine</option>{machinesQuery.data?.content.map(item=><option key={item.id} value={item.id}>{item.name} · {item.machineCode}</option>)}</select></div><div className="w-full sm:w-52"><label htmlFor="range" className="mb-1.5 block text-[11px] font-medium text-slate-600">Time range</label><select id="range" value={range} onChange={event=>setRange(event.target.value as Range)} className="h-10 w-full rounded-md border border-slate-200 bg-white px-3 text-xs text-slate-700 outline-none focus:border-amber-500">{rangeOptions.map(option=><option key={option.value} value={option.value}>{option.label}</option>)}</select></div><span className="flex-1"/>{readingsQuery.dataUpdatedAt>0 && <span className="text-[10px] text-slate-400">Updated {format(new Date(readingsQuery.dataUpdatedAt),"HH:mm:ss")}</span>}</section>
    {!selectedMachine && <div className="rounded-lg border border-dashed border-slate-300 bg-white py-16 text-center"><Activity className="mx-auto mb-3 text-slate-300" size={28}/><p className="text-sm font-semibold text-slate-700">Select a machine to view its readings</p><p className="mt-1 text-xs text-slate-400">Choose equipment above to inspect sensor history and limits.</p></div>}
    {selectedMachine && readingsQuery.isLoading && <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">{[0,1,2,3].map(i=><div key={i} className="h-28 animate-pulse rounded-lg bg-white"/>)}</div>}
    {selectedMachine && readingsQuery.isError && <ErrorBanner message="Could not load sensor history." retry={()=>void readingsQuery.refetch()}/>}
    {selectedMachine && readingsQuery.data && <>
      <div className="flex flex-col justify-between gap-2 sm:flex-row sm:items-center"><div><h2 className="text-sm font-semibold text-slate-800">{machine?.name ?? `Machine ${machineId}`}</h2><p className="mt-1 text-[11px] text-slate-400">{machine?.machineCode} · {machine?.machineType} · {readingsQuery.data.totalElements} total readings{machinesQuery.data && machinesQuery.data.totalElements > machinesQuery.data.content.length ? " · machine selector limited to 100" : ""}</p></div><span className="text-[10px] text-slate-400">Showing up to 100 most recent readings</span></div>
      {thresholdAlerts.length > 0 && <section role="alert" className="rounded-lg border border-amber-200 bg-amber-50 p-4"><div className="mb-3 flex items-center gap-2 text-xs font-semibold text-amber-900"><AlertCircle size={15}/>Latest reading exceeds configured limits</div><div className="flex flex-wrap gap-2">{thresholdAlerts.map(({metric,result,value})=><span key={metric.key} className={`rounded-full px-2.5 py-1 text-[10px] font-medium ${result.state === "critical" ? "bg-rose-100 text-rose-800" : "bg-amber-100 text-amber-800"}`}>{metric.label}: {value} {result.text}</span>)}</div></section>}
      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">{metrics.map(metric=>{const Icon=metric.icon; const value=latest?.[metric.key] ?? null; const limit=machine?.operatingLimits.find(item=>item.parameterKey.toUpperCase()===metric.parameter); const result=assess(value,limit); return <div key={metric.key} className="rounded-lg border border-slate-200 bg-white p-4"><div className="flex items-center justify-between"><span className="text-[11px] font-medium text-slate-500">{metric.label}</span><Icon size={16} className="text-slate-400"/></div><div className="mt-3 flex items-end justify-between"><span className="text-2xl font-semibold text-slate-800">{value ?? "—"}<small className="ml-1 text-xs font-normal text-slate-400">{metric.unit}</small></span><span className={`rounded-full px-2 py-1 text-[9px] font-medium ${result.state === "critical" ? "bg-rose-50 text-rose-700" : result.state === "warning" ? "bg-amber-50 text-amber-700" : "bg-emerald-50 text-emerald-700"}`}>{result.state === "normal" ? "Normal" : result.state === "critical" ? "Critical" : "Warning"}</span></div><p className="mt-2 text-[10px] text-slate-400">{limit ? `${limit.minimumValue ?? "No min"} – ${limit.maximumValue ?? "No max"} ${limit.unit ?? ""}` : "No operating limits configured"}</p></div>})}</div>
      {filteredReadings.length === 0 ? <div className="rounded-lg border border-slate-200 bg-white p-12 text-center"><Activity className="mx-auto mb-3 text-slate-300"/><p className="text-sm font-semibold text-slate-700">No readings in this time range</p><p className="mt-1 text-xs text-slate-400">Try a wider range. Only the 100 most recent readings are loaded.</p></div> : <div className="grid gap-4 xl:grid-cols-2"><Chart title="Temperature history" unit={machine?.operatingLimits.find(limit=>limit.parameterKey.toUpperCase()==="TEMPERATURE")?.unit ?? "°"} data={filteredReadings} dataKey="temperature" color="#c9852c"/><Chart title="Vibration history" unit={machine?.operatingLimits.find(limit=>limit.parameterKey.toUpperCase()==="VIBRATION")?.unit ?? ""} data={filteredReadings} dataKey="vibration" color="#3976b8"/></div>}
      <section className="overflow-hidden rounded-lg border border-slate-200 bg-white"><div className="border-b border-slate-100 px-5 py-4"><h2 className="text-xs font-semibold text-slate-800">Reading history</h2><p className="mt-1 text-[10px] text-slate-400">Most recent page returned by the sensor history API.</p></div><div className="overflow-x-auto"><table className="w-full min-w-[760px] text-left"><thead className="bg-slate-50 text-[10px] uppercase tracking-wide text-slate-500"><tr>{["Recorded at","Temperature","Vibration","Operating hours","Noise level","Threshold status"].map(title=><th key={title} className="px-4 py-3 font-semibold">{title}</th>)}</tr></thead><tbody className="divide-y divide-slate-100">{filteredReadings.map(row=><ReadingRow key={row.id} reading={row} limits={machine?.operatingLimits ?? []}/>)}</tbody></table></div><div className="border-t border-slate-100 px-4 py-3 text-[10px] text-slate-400">Showing {filteredReadings.length} of {readingsQuery.data.totalElements} readings returned in the loaded page.</div></section>
      <section className="overflow-hidden rounded-lg border border-slate-200 bg-white"><div className="border-b border-slate-100 px-5 py-4"><h2 className="text-xs font-semibold text-slate-800">Recent incidents</h2><p className="mt-1 text-[10px] text-slate-400">Includes automatic alerts and manually reported incidents.</p></div>{incidentsQuery.isLoading ? <p className="p-5 text-xs text-slate-400">Loading incidents…</p> : incidentsQuery.data?.content.length ? <div className="divide-y divide-slate-100">{incidentsQuery.data.content.map(item=><div key={item.id} className="flex flex-wrap items-center justify-between gap-2 px-5 py-3"><div><p className="text-xs font-semibold text-slate-700">{item.title}</p><p className="mt-1 text-[10px] text-slate-500">{item.manualReport ? "Reported" : "Automatically detected"} · {item.description}</p><p className="mt-1 text-[10px] text-slate-400">{format(new Date(item.detectedAt),"PPpp")}</p></div><span className="rounded-full bg-slate-100 px-2 py-1 text-[9px] text-slate-600">{item.severity} · {item.status} · Diagnosis {item.diagnosisStatus}</span></div>)}</div> : <p className="p-8 text-center text-xs text-slate-400">No incidents for this machine.</p>}</section>
    </>}
  </div>;
}

function Chart({ title, unit, data, dataKey, color }: { title: string; unit: string; data: SensorReading[]; dataKey: "temperature" | "vibration"; color: string }) {
  return <section className="rounded-lg border border-slate-200 bg-white"><div className="border-b border-slate-100 px-5 py-4"><h2 className="text-xs font-semibold text-slate-800">{title}</h2><p className="mt-1 text-[10px] text-slate-400">{data.length} data points · {unit || "No unit specified"}</p></div><div className="h-[280px] p-4"><ResponsiveContainer width="100%" height="100%"><LineChart data={data} margin={{top:8,right:12,bottom:4,left:0}}><CartesianGrid stroke="#edf0f3" vertical={false}/><XAxis dataKey="recordedAt" tickFormatter={value=>format(new Date(value),"MMM d HH:mm")} tick={{fontSize:9}} minTickGap={24}/><YAxis tick={{fontSize:10}} width={38}/><Tooltip labelFormatter={value=>format(new Date(String(value)),"PPpp")}/><Legend wrapperStyle={{fontSize:10}}/><Line type="monotone" dataKey={dataKey} name={`${title} (${unit || "unit not set"})`} stroke={color} strokeWidth={2} dot={false} connectNulls/></LineChart></ResponsiveContainer></div></section>;
}

function ReadingRow({ reading, limits }: { reading: SensorReading; limits: MachineOperatingLimit[] }) {
  const values: Array<{ parameter: string; value: number | null }> = [{parameter:"TEMPERATURE",value:reading.temperature},{parameter:"VIBRATION",value:reading.vibration},{parameter:"OPERATING_HOURS",value:reading.operatingHours},{parameter:"NOISE_LEVEL",value:reading.noiseLevel}];
  const alerts = values.map(item=>({ ...item, result: assess(item.value, limits.find(limit=>limit.parameterKey.toUpperCase()===item.parameter)) })).filter(item=>item.result.state!=="normal");
  return <tr className="hover:bg-slate-50/70"><td className="whitespace-nowrap px-4 py-3 text-[11px] text-slate-600">{format(new Date(reading.recordedAt),"PPpp")}</td><td className="px-4 py-3 text-xs text-slate-700">{reading.temperature ?? "—"}</td><td className="px-4 py-3 text-xs text-slate-700">{reading.vibration ?? "—"}</td><td className="px-4 py-3 text-xs text-slate-700">{reading.operatingHours ?? "—"}</td><td className="px-4 py-3 text-xs text-slate-700">{reading.noiseLevel ?? "—"}</td><td className="px-4 py-3">{alerts.length ? <div className="flex flex-wrap gap-1">{alerts.map(item=><span key={item.parameter} className={`rounded px-1.5 py-1 text-[9px] ${item.result.state === "critical" ? "bg-rose-50 text-rose-700" : "bg-amber-50 text-amber-700"}`}>{item.parameter.replaceAll("_"," ")}: {item.result.state}</span>)}</div> : <span className="text-[10px] text-emerald-700">Within limits</span>}</td></tr>;
}

function ErrorBanner({ message, retry }: { message: string; retry: () => void }) {
  return <div role="alert" className="flex items-center justify-between rounded-md border border-rose-200 bg-rose-50 px-4 py-3 text-xs text-rose-700"><span className="flex items-center gap-2"><AlertCircle size={14}/>{message}</span><button onClick={retry} className="flex items-center gap-1 font-semibold"><RefreshCw size={12}/>Retry</button></div>;
}


