"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ArrowLeft, LoaderCircle } from "lucide-react";
import axios from "axios";
import { useMachines } from "@/features/machines/use-machines";
import { useCreateIncident } from "@/features/incidents/use-incidents";
import type { IncidentSeverity } from "@/types/incidents";

const optionalNumber=z.preprocess(value=>value===""||value===undefined?undefined:Number(value),z.number().finite().optional());
const schema=z.object({
  machineId:z.coerce.number().int().positive("Select a machine."),
  title:z.string().trim().min(3,"Enter a title.").max(180),
  description:z.string().trim().min(5,"Describe what happened.").max(2000),
  symptoms:z.string().trim().min(3,"Describe the observed symptoms.").max(2000),
  severity:z.enum(["LOW","MEDIUM","HIGH","CRITICAL"]),
  observedTemperature:optionalNumber, observedVibration:optionalNumber,
  observedOperatingHours:optionalNumber, observedNoiseLevel:optionalNumber,
  occurredAt:z.string().optional(),
});
type Values=z.input<typeof schema>;
const numericFields=[
  ["observedTemperature","Observed temperature"],
  ["observedVibration","Observed vibration"],
  ["observedOperatingHours","Operating hours"],
  ["observedNoiseLevel","Observed noise level"],
] as const;

export function IncidentReportPage(){
  const router=useRouter();
  const search=useSearchParams();
  const presetMachine=search.get("machineId")??"";
  const machines=useMachines(0,100);
  const create=useCreateIncident();
  const form=useForm<Values>({resolver:zodResolver(schema),defaultValues:{machineId:presetMachine,title:"",description:"",symptoms:"",severity:"MEDIUM",occurredAt:"",observedTemperature:"",observedVibration:"",observedOperatingHours:"",observedNoiseLevel:""}});
  const submit=form.handleSubmit(async values=>{
    try{
      const incident=await create.mutateAsync({
        machineId:Number(values.machineId),title:values.title,description:values.description,symptoms:values.symptoms,
        severity:values.severity as IncidentSeverity,
        observedTemperature:values.observedTemperature===""?null:Number(values.observedTemperature),
        observedVibration:values.observedVibration===""?null:Number(values.observedVibration),
        observedOperatingHours:values.observedOperatingHours===""?null:Number(values.observedOperatingHours),
        observedNoiseLevel:values.observedNoiseLevel===""?null:Number(values.observedNoiseLevel),
        occurredAt:values.occurredAt?new Date(values.occurredAt).toISOString():null,
      });
      router.push(`/incidents/${incident.id}`);
    }catch{/* shown in the form */}
  });
  const errorMessage=axios.isAxiosError<{message?:string}>(create.error)?create.error.response?.data?.message??`Request failed (${create.error.response?.status??"network error"}).`:create.error instanceof Error?create.error.message:"Could not report incident.";
  return <div className="mx-auto max-w-3xl space-y-5">
    <div><Link href="/incidents" className="mb-3 inline-flex items-center gap-1 text-[11px] text-slate-500 no-underline"><ArrowLeft size={13}/> Incidents</Link><p className="mb-2 text-[11px] text-slate-400">Workspace / Incidents / Report</p><h1 className="text-[22px] font-semibold text-slate-900">Report an incident</h1><p className="mt-1 text-xs text-slate-500">Record what was observed. Diagnosis will run in the background and may report insufficient evidence.</p></div>
    {machines.isError?<section role="alert" className="rounded-lg border border-rose-200 bg-rose-50 p-5 text-xs text-rose-700">Could not load machines for this report. Return to Incidents and retry after checking your connection.</section>:machines.isLoading?<div className="h-32 animate-pulse rounded-lg bg-white"/>:<form onSubmit={submit} className="rounded-lg border border-slate-200 bg-white">
      <div className="grid gap-4 p-5 sm:grid-cols-2">
        <Field label="Machine" error={form.formState.errors.machineId?.message}><select {...form.register("machineId")} className="h-10 w-full rounded border border-slate-200 bg-white px-3 text-xs"><option value="">Select a machine</option>{machines.data?.content.map(machine=><option key={machine.id} value={machine.id}>{machine.name} · {machine.machineCode}</option>)}</select></Field>
        <Field label="Severity" error={form.formState.errors.severity?.message}><select {...form.register("severity")} className="h-10 w-full rounded border border-slate-200 bg-white px-3 text-xs">{["LOW","MEDIUM","HIGH","CRITICAL"].map(value=><option key={value}>{value}</option>)}</select></Field>
        <div className="sm:col-span-2"><Field label="Incident title" error={form.formState.errors.title?.message}><input {...form.register("title")} maxLength={180} className="h-10 w-full rounded border border-slate-200 px-3 text-xs" placeholder="Short summary of the issue"/></Field></div>
        <div className="sm:col-span-2"><Field label="Description" error={form.formState.errors.description?.message}><textarea {...form.register("description")} rows={3} maxLength={2000} className="w-full rounded border border-slate-200 p-3 text-xs" placeholder="What happened and what is the impact?"/></Field></div>
        <div className="sm:col-span-2"><Field label="Observed symptoms" error={form.formState.errors.symptoms?.message}><textarea {...form.register("symptoms")} rows={3} maxLength={2000} className="w-full rounded border border-slate-200 p-3 text-xs" placeholder="Describe sounds, smells, visible behavior, or operator observations."/></Field></div>
        {numericFields.map(([name,label])=><Field key={name} label={`${label} (optional)`} error={form.formState.errors[name]?.message}><input type="number" step="any" {...form.register(name)} className="h-10 w-full rounded border border-slate-200 px-3 text-xs" placeholder="Not observed"/></Field>)}
        <Field label="Occurred at (optional)" error={form.formState.errors.occurredAt?.message}><input type="datetime-local" {...form.register("occurredAt")} className="h-10 w-full rounded border border-slate-200 px-3 text-xs"/></Field>
        <p className="self-end text-[10px] leading-5 text-slate-400">Only readings you enter are attached. Empty readings remain unknown and are never inferred from other times.</p>
      </div>
      {create.isError&&<p role="alert" className="mx-5 mb-3 rounded border border-rose-200 bg-rose-50 p-3 text-xs text-rose-700">{errorMessage}</p>}
      <div className="flex justify-end gap-2 border-t border-slate-100 p-4"><Link href="/incidents" className="rounded border border-slate-200 px-3 py-2 text-xs text-slate-600 no-underline">Cancel</Link><button disabled={create.isPending} className="inline-flex items-center gap-2 rounded bg-[#17283d] px-3 py-2 text-xs font-semibold text-white disabled:opacity-50">{create.isPending&&<LoaderCircle size={13} className="animate-spin"/>}Submit incident</button></div>
    </form>}
  </div>;
}

function Field({label,error,children}:{label:string;error?:string;children:React.ReactNode}){return <label className="block space-y-1.5"><span className="block text-xs font-medium text-slate-700">{label}</span>{children}{error&&<span className="block text-[10px] text-rose-600">{error}</span>}</label>}
