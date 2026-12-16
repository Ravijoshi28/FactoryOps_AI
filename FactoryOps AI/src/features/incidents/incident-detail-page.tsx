"use client";

import { useMemo } from "react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { useQuery } from "@tanstack/react-query";
import { AlertCircle, ArrowLeft, CheckCircle2, Clock3, Cpu, ShieldAlert } from "lucide-react";
import { format, formatDistanceToNow } from "date-fns";
import { api } from "@/lib/api/axios";
import { useAuth } from "@/features/auth/auth-provider";
import { useIncident, useIncidentDiagnosis, useUpdateIncidentStatus } from "@/features/incidents/use-incidents";
import type { IncidentStatus } from "@/types/incidents";
import type { Page } from "@/types/machines";
import type { SensorReading } from "@/types/monitoring";
import type { MaintenanceRecord } from "@/types/maintenance";
import { DiagnosisPanel } from "@/features/incidents/diagnosis-panel";

const allowed: Record<IncidentStatus, IncidentStatus[]> = {
  OPEN: ["INVESTIGATING","CLOSED"],
  INVESTIGATING: ["DIAGNOSED","RESOLVED","CLOSED"],
  DIAGNOSED: ["AWAITING_APPROVAL","RESOLVED","CLOSED"],
  AWAITING_APPROVAL: ["DIAGNOSED","IN_PROGRESS","CLOSED"],
  IN_PROGRESS: ["DIAGNOSED","RESOLVED"],
  RESOLVED: ["INVESTIGATING","CLOSED"],
  CLOSED: [],
};
const managerOnly: IncidentStatus[] = ["AWAITING_APPROVAL","IN_PROGRESS","CLOSED"];
const severityStyle: Record<string,string> = { CRITICAL:"bg-rose-100 text-rose-800", HIGH:"bg-orange-50 text-orange-800", MEDIUM:"bg-amber-50 text-amber-800", LOW:"bg-slate-100 text-slate-600" };
const actionLabel: Record<IncidentStatus,string> = { OPEN:"Open", INVESTIGATING:"Start investigation", DIAGNOSED:"Mark diagnosed", AWAITING_APPROVAL:"Request approval", IN_PROGRESS:"Start work", RESOLVED:"Resolve incident", CLOSED:"Close incident" };

export function IncidentDetailPage() {
  const params=useParams<{incidentId:string}>();
  const id=Number(params.incidentId);
  const {user}=useAuth();
  const role=user?.role??"";
  const canUpdate=role!=="OPERATOR";
  const isManager=["OWNER","ADMIN","MANAGER"].includes(role);
  const query=useIncident(id);
  const mutation=useUpdateIncidentStatus(id);
  const incident=query.data?.incident;
  const diagnosisQuery=useIncidentDiagnosis(id, incident?.diagnosisStatus??"PENDING");
  const sensors=useQuery({queryKey:["incident-sensors",incident?.machineId],queryFn:async()=>(await api.get<Page<SensorReading>>(`/machines/${incident!.machineId}/sensor-readings`,{params:{page:0,size:100,sort:"recordedAt,desc"}})).data,enabled:!!incident?.machineId,staleTime:60_000});
  const maintenance=useQuery({queryKey:["incident-maintenance",incident?.machineId],queryFn:async()=>(await api.get<Page<MaintenanceRecord>>(`/machines/${incident!.machineId}/maintenance-records`,{params:{page:0,size:20,sort:"performedAt,desc"}})).data,enabled:!!incident?.machineId,staleTime:60_000});
  const nearestReading=useMemo(()=>{
    if(!incident||incident.manualReport||!sensors.data?.content.length)return null;
    const at=new Date(incident.detectedAt).getTime();
    return [...sensors.data.content].sort((a,b)=>Math.abs(new Date(a.recordedAt).getTime()-at)-Math.abs(new Date(b.recordedAt).getTime()-at))[0];
  },[incident,sensors.data?.content]);
  const sortedHistory=[...(query.data?.statusHistory??[])].sort((a,b)=>new Date(a.changedAt).getTime()-new Date(b.changedAt).getTime());
  const changeStatus=async(status:IncidentStatus)=>{
    if(status==="CLOSED"&&!window.confirm("Close this incident? This action cannot be reversed."))return;
    try{await mutation.mutateAsync(status);}catch{/* failure displayed in the page */}
  };

  if(query.isLoading)return <div className="space-y-4"><div className="h-8 w-72 animate-pulse rounded bg-slate-200"/><div className="h-64 animate-pulse rounded-lg bg-white"/></div>;
  if(query.isError||!incident)return <div className="rounded-lg border border-rose-200 bg-rose-50 p-8 text-center"><AlertCircle className="mx-auto mb-2 text-rose-500"/><p className="text-sm font-semibold text-slate-800">Incident unavailable</p><p className="mt-1 text-xs text-slate-500">It may not exist or you may not have access.</p><button onClick={()=>void query.refetch()} className="mt-3 text-xs font-semibold text-blue-700">Retry</button></div>;
  const nextStatuses=allowed[incident.status].filter(status=>!managerOnly.includes(status)||isManager);

  return <div className="space-y-5"><div><Link href="/incidents" className="mb-3 inline-flex items-center gap-1 text-[11px] font-medium text-slate-500 no-underline hover:text-slate-900"><ArrowLeft size={13}/> All incidents</Link><p className="mb-2 text-[11px] text-slate-400">Workspace / Incidents / INC-{incident.id}</p><div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end"><div><div className="mb-2 flex flex-wrap items-center gap-2"><span className={`rounded-full px-2.5 py-1 text-[10px] font-semibold ${severityStyle[incident.severity]}`}>{incident.severity}</span><span className="rounded-full bg-slate-100 px-2.5 py-1 text-[10px] font-medium text-slate-600">{incident.status.replaceAll("_"," ")}</span><span className="text-[10px] text-slate-400">Detected {formatDistanceToNow(new Date(incident.detectedAt),{addSuffix:true})}</span></div><h1 className="text-[22px] font-semibold tracking-tight text-slate-900">{incident.title}</h1><p className="mt-1 text-xs text-slate-500">{incident.machineName} · {incident.machineCode}</p></div>{canUpdate&&nextStatuses.length>0&&<div className="flex flex-wrap gap-2">{nextStatuses.map(status=><button key={status} disabled={mutation.isPending} onClick={()=>void changeStatus(status)} className={`rounded-md border px-3 py-2 text-[11px] font-semibold disabled:opacity-50 ${status==="CLOSED"?"border-rose-200 text-rose-700 hover:bg-rose-50":"border-slate-200 bg-white text-slate-700 hover:bg-slate-50"}`}>{actionLabel[status]}</button>)}</div>}</div></div>
    {mutation.isError&&<div role="alert" className="rounded-md border border-rose-200 bg-rose-50 px-4 py-3 text-xs text-rose-700">Could not update incident status. The backend may have rejected this transition or your role may not be authorized.</div>}
    <div className="grid gap-4 xl:grid-cols-[1.2fr_.8fr]"><div className="space-y-4"><section className="rounded-lg border border-slate-200 bg-white"><div className="flex items-center gap-2 border-b border-slate-100 px-5 py-4"><ShieldAlert size={15} className="text-slate-500"/><h2 className="text-xs font-semibold text-slate-800">Incident description</h2></div><div className="p-5"><p className="whitespace-pre-wrap text-xs leading-6 text-slate-600">{incident.description || "No description provided."}</p>{incident.symptoms&&<div className="mt-4 rounded-md bg-slate-50 p-4"><p className="mb-1 text-[10px] font-semibold uppercase tracking-wide text-slate-400">Observed symptoms</p><p className="whitespace-pre-wrap text-xs leading-5 text-slate-600">{incident.symptoms}</p></div>}<div className="mt-5 grid gap-4 border-t border-slate-100 pt-4 sm:grid-cols-2"><Info label="Incident ID" value={`INC-${incident.id}`}/><Info label="Reported by" value={incident.reportedByName??(incident.manualReport?"Unknown reporter":"Automatic detection")}/><Info label="Detected at" value={format(new Date(incident.detectedAt),"PPpp")}/><Info label="Resolved at" value={incident.resolvedAt?format(new Date(incident.resolvedAt),"PPpp"):"Not resolved"}/></div></div></section>
    <section className="rounded-lg border border-slate-200 bg-white"><div className="flex items-center gap-2 border-b border-slate-100 px-5 py-4"><Cpu size={15} className="text-slate-500"/><h2 className="text-xs font-semibold text-slate-800">{incident.manualReport?"Reported readings":"Sensor readings near detection"}</h2></div>{incident.manualReport?<div className="p-5">{[["Temperature",incident.observedTemperature],["Vibration",incident.observedVibration],["Operating hours",incident.observedOperatingHours],["Noise level",incident.observedNoiseLevel]].every(([,value])=>value==null)?<p className="text-xs text-slate-400">No readings were submitted with this report.</p>:<div className="grid grid-cols-2 gap-3 sm:grid-cols-4">{[["Temperature",incident.observedTemperature],["Vibration",incident.observedVibration],["Operating hours",incident.observedOperatingHours],["Noise level",incident.observedNoiseLevel]].map(([label,value])=><div key={String(label)} className="rounded-md bg-slate-50 p-3"><p className="text-[10px] text-slate-400">{label} · reported</p><p className="mt-1 text-sm font-semibold text-slate-700">{value??"—"}</p></div>)}</div>}</div>:sensors.isLoading?<div className="space-y-3 p-5"><div className="h-9 animate-pulse rounded bg-slate-100"/><div className="h-9 animate-pulse rounded bg-slate-100"/></div>:sensors.isError?<p className="p-5 text-xs text-slate-500">Could not load sensor readings.</p>:nearestReading?<div className="p-5"><p className="mb-3 text-[10px] text-slate-400">Closest available reading · {format(new Date(nearestReading.recordedAt),"PPpp")}</p><div className="grid grid-cols-2 gap-3 sm:grid-cols-4">{[["Temperature",nearestReading.temperature],["Vibration",nearestReading.vibration],["Operating hours",nearestReading.operatingHours],["Noise level",nearestReading.noiseLevel]].map(([label,value])=><div key={String(label)} className="rounded-md bg-slate-50 p-3"><p className="text-[10px] text-slate-400">{label}</p><p className="mt-1 text-sm font-semibold text-slate-700">{value??"—"}</p></div>)}</div><p className="mt-3 text-[10px] text-slate-400">Selected from up to 100 recent machine readings; values are not guaranteed to be from the exact detection instant.</p></div>:<p className="p-5 text-xs text-slate-400">No sensor readings available for this machine.</p>}</section>
    <DiagnosisPanel diagnosis={diagnosisQuery.data??null} status={incident.diagnosisStatus}
      loading={diagnosisQuery.isLoading} error={diagnosisQuery.isError} retry={()=>void diagnosisQuery.refetch()}/>
    </div><div className="space-y-4"><section className="rounded-lg border border-slate-200 bg-white"><div className="flex items-center gap-2 border-b border-slate-100 px-5 py-4"><Clock3 size={15} className="text-slate-500"/><h2 className="text-xs font-semibold text-slate-800">Status timeline</h2></div>{sortedHistory.length?<ol className="space-y-0 px-5 py-2">{sortedHistory.map((entry,index)=><li key={`${entry.changedAt}-${index}`} className="relative flex gap-3 py-3"><div className="relative flex w-4 justify-center"><span className={`z-10 mt-1 h-2.5 w-2.5 rounded-full ${index===sortedHistory.length-1?"bg-amber-500":"bg-slate-300"}`}/>{index<sortedHistory.length-1&&<span className="absolute top-4 h-full w-px bg-slate-200"/>}</div><div className="min-w-0 flex-1"><p className="text-[11px] font-medium text-slate-700">{entry.fromStatus?`${entry.fromStatus.replaceAll("_"," ")} → `:"Incident created as "}{entry.toStatus.replaceAll("_"," ")}</p><p className="mt-1 text-[10px] text-slate-400">{format(new Date(entry.changedAt),"PPpp")} · User {entry.actorUserId}</p></div></li>)}</ol>:<p className="p-5 text-xs text-slate-400">No status history returned.</p>}</section>
    <section className="rounded-lg border border-slate-200 bg-white"><div className="flex items-center justify-between border-b border-slate-100 px-5 py-4"><div className="flex items-center gap-2"><CheckCircle2 size={15} className="text-slate-500"/><h2 className="text-xs font-semibold text-slate-800">Maintenance history</h2></div><Link href={`/machines/${incident.machineId}`} className="text-[10px] font-medium text-blue-700 no-underline">Machine details</Link></div>{maintenance.isLoading?<div className="space-y-3 p-5"><div className="h-9 animate-pulse rounded bg-slate-100"/><div className="h-9 animate-pulse rounded bg-slate-100"/></div>:maintenance.isError?<p className="p-5 text-xs text-slate-500">Could not load maintenance records.</p>:maintenance.data?.content.length?<div className="divide-y divide-slate-100">{maintenance.data.content.slice(0,5).map(record=><div key={record.id} className="px-5 py-3"><p className="text-[11px] font-semibold text-slate-700">{record.maintenanceType.replaceAll("_"," ")}</p><p className="mt-1 text-[10px] text-slate-500">{record.description}</p><p className="mt-1 text-[10px] text-slate-400">{record.performedByName??"Technician"} · {format(new Date(record.performedAt),"PP")}</p></div>)}</div>:<p className="p-5 text-xs text-slate-400">No maintenance records are linked to this incident.</p>}</section></div></div>
  </div>;
}

function Info({label,value}:{label:string;value:string}){return <div><p className="text-[10px] font-medium uppercase tracking-wide text-slate-400">{label}</p><p className="mt-1 text-[11px] font-medium text-slate-700">{value}</p></div>}


