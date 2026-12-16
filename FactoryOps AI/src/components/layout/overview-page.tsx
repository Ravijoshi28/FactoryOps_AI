"use client";

import Link from "next/link";
import { useMemo } from "react";
import { AlertCircle, ArrowRight, Boxes, Factory, Plus, RefreshCw, ShieldAlert, Wrench } from "lucide-react";
import { CartesianGrid, Legend, Line, LineChart, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis, Bar, BarChart, Cell } from "recharts";
import { format, subDays } from "date-fns";
import { useOverviewData } from "@/features/dashboard/use-overview-data";

const statusLabel: Record<string, string> = { OPERATIONAL: "Operational", WARNING: "Warning", CRITICAL: "Critical", UNDER_MAINTENANCE: "In maintenance", OFFLINE: "Offline" };
const statusClass: Record<string, string> = { OPERATIONAL: "bg-emerald-50 text-emerald-700", WARNING: "bg-amber-50 text-amber-700", CRITICAL: "bg-rose-50 text-rose-700", UNDER_MAINTENANCE: "bg-blue-50 text-blue-700", OFFLINE: "bg-slate-100 text-slate-600" };
const chartColors = ["#c9852c", "#3976b8", "#28815f", "#9a6ab4", "#d15b50"];
const statusColors: Record<string, string> = { OPERATIONAL: "#24835b", WARNING: "#d8992f", CRITICAL: "#c44848", UNDER_MAINTENANCE: "#3976b8", OFFLINE: "#9aa3af" };

export function OverviewPage() {
  const { data, isLoading, isError, error, refetch, isFetching } = useOverviewData();
  const machines = useMemo(() => data?.machines.content ?? [], [data?.machines.content]);
  const incidents = useMemo(() => data?.incidents.content ?? [], [data?.incidents.content]);
  const orders = data?.orders.content ?? [];
  const inventory = data?.inventory.content ?? [];
  const operational = machines.filter(m => m.status === "OPERATIONAL").length;
  const attention = machines.filter(m => ["WARNING", "CRITICAL", "OFFLINE"].includes(m.status)).length;
  const openIncidents = incidents.filter(i => !["RESOLVED", "CLOSED"].includes(i.status)).length;
  const pendingOrders = orders.filter(o => ["PENDING", "APPROVED", "ASSIGNED", "IN_PROGRESS"].includes(o.status)).length;
  const lowStock = inventory.filter(item => item.lowStock).length;
  const cards = [
    { label: "Total machines", value: data?.machines.totalElements, meta: "All registered equipment", icon: Factory, tone: "slate" },
    { label: "Operational", value: operational, meta: "Of first 100 machines", icon: Factory, tone: "green" },
    { label: "Needs attention", value: attention, meta: "Of first 100 machines", icon: ShieldAlert, tone: "amber" },
    { label: "Open incidents", value: openIncidents, meta: "Of latest 100 records", icon: AlertCircle, tone: "red" },
    { label: "Pending work orders", value: pendingOrders, meta: "Of latest 100 records", icon: Wrench, tone: "blue" },
    { label: "Low stock items", value: lowStock, meta: "Of first 100 records", icon: Boxes, tone: "amber" },
  ];
  const tone: Record<string, string> = { slate: "bg-slate-100 text-slate-600", green: "bg-emerald-50 text-emerald-700", amber: "bg-amber-50 text-amber-700", red: "bg-rose-50 text-rose-700", blue: "bg-blue-50 text-blue-700" };
  const sensorSeries = useMemo(() => {
    const rows = new Map<string, Record<string, string | number | null>>();
    data?.sensorReadings.forEach(({ machine, readings }) => readings.content.forEach(reading => {
      const row = rows.get(reading.recordedAt) ?? { recordedAt: reading.recordedAt };
      row[`m${machine.id}_temperature`] = reading.temperature;
      row[`m${machine.id}_vibration`] = reading.vibration;
      rows.set(reading.recordedAt, row);
    }));
    return [...rows.values()].sort((a,b)=>String(a.recordedAt).localeCompare(String(b.recordedAt)));
  }, [data?.sensorReadings]);
  const statusData = useMemo(() => ["OPERATIONAL","WARNING","CRITICAL","UNDER_MAINTENANCE","OFFLINE"].map(status=>({ name: statusLabel[status], status, value: machines.filter(m=>m.status===status).length })).filter(item=>item.value>0), [machines]);
  const activityData = useMemo(() => {
    const days = Array.from({ length: 14 }, (_,i)=>{
      const date = subDays(new Date(), 13-i);
      const key = format(date,"yyyy-MM-dd");
      const incidentCount = incidents.filter(item=>format(new Date(item.detectedAt),"yyyy-MM-dd")===key).length;
      const maintenanceCount = data?.maintenance.reduce((count,item)=>count+item.records.content.filter(record=>format(new Date(record.performedAt),"yyyy-MM-dd")===key).length,0) ?? 0;
      return { day: format(date,"MMM d"), incidents: incidentCount, maintenance: maintenanceCount };
    });
    return days;
  }, [data?.maintenance, incidents]);

  return <div className="space-y-6">
    <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end"><div><div className="mb-2 flex items-center gap-2 text-[11px] text-slate-400"><span>Organization {data ? "workspace" : "overview"}</span><span>/</span><span>Overview</span></div><h1 className="text-[22px] font-semibold tracking-[-.02em] text-slate-900">Operations overview</h1><p className="mt-1.5 text-[12px] text-slate-500">Current equipment health and maintenance activity across your facility.</p></div><div className="flex gap-2 self-start sm:self-auto"><Link href="/incidents/new" className="flex h-9 items-center gap-2 rounded-md bg-[#17283d] px-3 text-[11px] font-semibold text-white no-underline"><Plus size={14}/>Report incident</Link><button onClick={() => void refetch()} className="flex h-9 items-center gap-2 rounded-md border border-slate-200 bg-white px-3 text-[11px] font-medium text-slate-600 shadow-sm"><RefreshCw size={14} className={isFetching ? "animate-spin" : ""}/>Refresh</button></div></div>
    {isError && <div role="alert" className="flex items-center justify-between rounded-md border border-rose-200 bg-rose-50 px-4 py-3 text-xs text-rose-700"><span>{(error as Error).message || "Could not load overview data."}</span><button onClick={() => void refetch()} className="font-semibold">Retry</button></div>}
    <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">{cards.map(({label,value,meta,icon:Icon,tone:color})=><div key={label} className="rounded-lg border border-[#e5e8ed] bg-white p-4"><div className="flex items-center justify-between"><span className="text-[11px] font-medium text-slate-500">{label}</span><span className={`grid h-8 w-8 place-items-center rounded-md ${tone[color]}`}><Icon size={16}/></span></div><div className="mt-3 flex items-end justify-between"><span className="text-[26px] font-semibold leading-none tracking-tight text-slate-800">{isLoading ? "…" : value ?? "—"}</span><span className="text-right text-[10px] text-slate-400">{meta}</span></div></div>)}</div>
    <div className="grid gap-4 xl:grid-cols-2"><ChartPanel title="Temperature trends" subtitle="Latest readings across up to five machines" loading={isLoading} empty={!sensorSeries.length}><ResponsiveContainer width="100%" height="100%"><LineChart data={sensorSeries} margin={{top:8,right:12,bottom:4,left:0}}><CartesianGrid stroke="#edf0f3" vertical={false}/><XAxis dataKey="recordedAt" tickFormatter={value=>format(new Date(value),"HH:mm")} tick={{fontSize:10}}/><YAxis tick={{fontSize:10}} width={36}/><Tooltip labelFormatter={value=>format(new Date(String(value)),"PPp")}/><Legend wrapperStyle={{fontSize:10}}/>{data?.sensorReadings.map(({machine},i)=><Line key={machine.id} type="monotone" dataKey={`m${machine.id}_temperature`} name={machine.name} stroke={chartColors[i%chartColors.length]} dot={false} connectNulls/>)}</LineChart></ResponsiveContainer></ChartPanel><ChartPanel title="Vibration trends" subtitle="Latest readings across up to five machines" loading={isLoading} empty={!sensorSeries.length}><ResponsiveContainer width="100%" height="100%"><LineChart data={sensorSeries} margin={{top:8,right:12,bottom:4,left:0}}><CartesianGrid stroke="#edf0f3" vertical={false}/><XAxis dataKey="recordedAt" tickFormatter={value=>format(new Date(value),"HH:mm")} tick={{fontSize:10}}/><YAxis tick={{fontSize:10}} width={36}/><Tooltip labelFormatter={value=>format(new Date(String(value)),"PPp")}/><Legend wrapperStyle={{fontSize:10}}/>{data?.sensorReadings.map(({machine},i)=><Line key={machine.id} type="monotone" dataKey={`m${machine.id}_vibration`} name={machine.name} stroke={chartColors[i%chartColors.length]} dot={false} connectNulls/>)}</LineChart></ResponsiveContainer></ChartPanel></div>
    <div className="grid gap-4 xl:grid-cols-[1.3fr_.7fr]"><ChartPanel title="Incident and maintenance activity" subtitle="Fourteen days · incidents from latest 100 · maintenance across up to five machines" loading={isLoading} empty={!incidents.length && !data?.maintenance.some(item=>item.records.content.length)}><ResponsiveContainer width="100%" height="100%"><BarChart data={activityData} margin={{top:8,right:12,bottom:4,left:0}}><CartesianGrid stroke="#edf0f3" vertical={false}/><XAxis dataKey="day" tick={{fontSize:9}} interval={1}/><YAxis allowDecimals={false} tick={{fontSize:10}} width={28}/><Tooltip/><Legend wrapperStyle={{fontSize:10}}/><Bar dataKey="incidents" name="Incidents" fill="#c44848" radius={[3,3,0,0]}/><Bar dataKey="maintenance" name="Maintenance" fill="#3976b8" radius={[3,3,0,0]}/></BarChart></ResponsiveContainer></ChartPanel><ChartPanel title="Machine status" subtitle="Distribution across first 100 machines" loading={isLoading} empty={!machines.length}><div className="flex h-full items-center"><ResponsiveContainer width="100%" height="100%"><PieChart><Pie data={statusData} dataKey="value" nameKey="name" innerRadius={48} outerRadius={76} paddingAngle={2}>{statusData.map(item=><Cell key={item.status} fill={statusColors[item.status]}/>)}</Pie><Tooltip/><Legend layout="vertical" align="right" verticalAlign="middle" wrapperStyle={{fontSize:10}}/></PieChart></ResponsiveContainer></div></ChartPanel></div>
    <div className="grid gap-4 xl:grid-cols-[1.4fr_1fr]"><section className="rounded-lg border border-[#e5e8ed] bg-white"><div className="flex items-center justify-between border-b border-[#edf0f3] px-5 py-4"><div><h2 className="text-[13px] font-semibold text-slate-800">Machines requiring attention</h2><p className="mt-1 text-[11px] text-slate-400">Warning, critical, or offline machines</p></div><Link href="/machines?status=attention" className="flex items-center gap-1 text-[11px] font-medium text-slate-500 no-underline">All machines<ArrowRight size={13}/></Link></div>{isLoading ? <div className="space-y-3 p-5">{[0,1,2].map(i=><div key={i} className="h-12 animate-pulse rounded bg-slate-100"/>)}</div> : machines.filter(m=>["WARNING","CRITICAL","OFFLINE"].includes(m.status)).length ? <div className="divide-y divide-slate-100">{machines.filter(m=>["WARNING","CRITICAL","OFFLINE"].includes(m.status)).slice(0,5).map(machine=><Link key={machine.id} href={`/machines/${machine.id}`} className="flex items-center justify-between px-5 py-3 no-underline hover:bg-slate-50"><div><p className="text-xs font-semibold text-slate-700">{machine.name}</p><p className="mt-1 text-[10px] text-slate-400">{machine.machineCode} · {machine.machineType}</p></div><span className={`rounded-full px-2 py-1 text-[10px] font-medium ${statusClass[machine.status]}`}>{statusLabel[machine.status]}</span></Link>)}</div> : <div className="p-8 text-center text-xs text-slate-400">{data ? "No machines currently require attention." : "Machine status will appear here."}</div>}</section>
    <section className="rounded-lg border border-[#e5e8ed] bg-white"><div className="flex items-center justify-between border-b border-[#edf0f3] px-5 py-4"><div><h2 className="text-[13px] font-semibold text-slate-800">Recent incidents</h2><p className="mt-1 text-[11px] text-slate-400">Latest records from your organization</p></div><Link href="/incidents" className="flex items-center gap-1 text-[11px] font-medium text-slate-500 no-underline">All incidents<ArrowRight size={13}/></Link></div>{isLoading ? <div className="space-y-3 p-5">{[0,1,2].map(i=><div key={i} className="h-12 animate-pulse rounded bg-slate-100"/>)}</div> : incidents.length ? <div className="divide-y divide-slate-100">{incidents.slice(0,5).map(incident=><div key={incident.id} className="flex items-center justify-between gap-3 px-5 py-3"><div className="min-w-0"><p className="truncate text-xs font-semibold text-slate-700">{incident.title}</p><p className="mt-1 truncate text-[10px] text-slate-400">{incident.machineName} · {incident.status}</p></div><span className={`rounded-full px-2 py-1 text-[10px] font-medium ${incident.severity === "CRITICAL" || incident.severity === "HIGH" ? "bg-rose-50 text-rose-700" : "bg-slate-100 text-slate-600"}`}>{incident.severity}</span></div>)}</div> : <div className="p-8 text-center text-xs text-slate-400">{data ? "No incidents found." : "Incident activity will appear here."}</div>}</section></div>
    <p className="text-[10px] text-slate-400">Dashboard data uses the first 100 records from pageable APIs. Sensor and maintenance charts sample up to five machines; the backend has no aggregate dashboard endpoint.</p>
  </div>;
}

function ChartPanel({ title, subtitle, loading, empty, children }: { title: string; subtitle: string; loading: boolean; empty: boolean; children: React.ReactNode }) {
  return <section className="rounded-lg border border-[#e5e8ed] bg-white"><div className="border-b border-[#edf0f3] px-5 py-4"><h2 className="text-[13px] font-semibold text-slate-800">{title}</h2><p className="mt-1 text-[11px] text-slate-400">{subtitle}</p></div><div className="h-[270px] p-4">{loading ? <div className="h-full animate-pulse rounded bg-slate-100"/> : empty ? <div className="flex h-full items-center justify-center text-xs text-slate-400">No data returned by the backend.</div> : children}</div></section>;
}



