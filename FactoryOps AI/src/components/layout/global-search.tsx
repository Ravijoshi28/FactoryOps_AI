"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { useQuery } from "@tanstack/react-query";
import { AlertTriangle, Factory, LoaderCircle, Search, X } from "lucide-react";
import { getIncidents } from "@/lib/api/incidents.api";
import { getMachines } from "@/lib/api/machines.api";

export function GlobalSearch({ open, onClose }: { open: boolean; onClose: () => void }) {
  const [term, setTerm] = useState("");
  const normalized = term.trim().toLowerCase();
  const query = useQuery({
    queryKey: ["global-search", normalized],
    enabled: open && normalized.length >= 2,
    queryFn: async () => {
      const [machines, incidents] = await Promise.all([
        getMachines({ page: 0, size: 100 }),
        getIncidents({ page: 0, size: 100, sort: "detectedAt,desc" }),
      ]);
      return { machines: machines.content, incidents: incidents.content };
    },
    staleTime: 30_000,
  });
  const machineResults = useMemo(() => query.data?.machines.filter(machine => `${machine.name} ${machine.machineCode} ${machine.machineType} ${machine.manufacturer ?? ""} ${machine.modelNumber ?? ""}`.toLowerCase().includes(normalized)).slice(0, 5) ?? [], [query.data?.machines, normalized]);
  const incidentResults = useMemo(() => query.data?.incidents.filter(incident => `${incident.title} ${incident.machineName} ${incident.machineCode} ${incident.description}`.toLowerCase().includes(normalized)).slice(0, 5) ?? [], [query.data?.incidents, normalized]);

  useEffect(() => {
    if (!open) setTerm("");
    const closeOnEscape = (event: KeyboardEvent) => { if (event.key === "Escape") onClose(); };
    window.addEventListener("keydown", closeOnEscape);
    return () => window.removeEventListener("keydown", closeOnEscape);
  }, [open, onClose]);
  if (!open) return null;

  return <div className="fixed inset-0 z-[70] flex items-start justify-center bg-slate-950/40 px-4 pt-[12vh]" onMouseDown={event => { if (event.target === event.currentTarget) onClose(); }}><section role="dialog" aria-modal="true" aria-label="Search machines and incidents" className="w-full max-w-xl overflow-hidden rounded-xl border border-slate-200 bg-white shadow-2xl"><div className="flex items-center gap-3 border-b border-slate-100 px-4"><Search size={17} className="shrink-0 text-slate-400"/><input autoFocus value={term} onChange={event => setTerm(event.target.value)} placeholder="Search machines and incidents…" className="h-12 min-w-0 flex-1 text-sm outline-none"/><button aria-label="Close search" onClick={onClose} className="rounded p-1 text-slate-400 hover:bg-slate-100"><X size={16}/></button></div>{normalized.length<2?<p className="px-4 py-5 text-xs text-slate-400">Enter at least two characters. Searches the first 100 machines and incidents.</p>:query.isLoading?<div className="flex items-center gap-2 px-4 py-6 text-xs text-slate-500"><LoaderCircle size={14} className="animate-spin"/>Searching…</div>:query.isError?<div className="flex items-center gap-2 px-4 py-6 text-xs text-rose-700"><AlertTriangle size={14}/>Search failed. Check your connection and try again.</div>:machineResults.length+incidentResults.length===0?<p className="px-4 py-6 text-xs text-slate-500">No matching machines or incidents found.</p>:<div className="max-h-[60vh] overflow-y-auto p-2">{machineResults.length>0&&<div className="mb-2"><p className="px-2 py-2 text-[10px] font-semibold uppercase tracking-wide text-slate-400">Machines</p>{machineResults.map(machine=><Link key={machine.id} href={`/machines/${machine.id}`} onClick={onClose} className="flex items-center gap-3 rounded-md px-2 py-2.5 no-underline hover:bg-slate-50"><Factory size={15} className="text-slate-400"/><span className="min-w-0 flex-1"><span className="block truncate text-xs font-semibold text-slate-700">{machine.name}</span><span className="mt-0.5 block text-[10px] text-slate-400">{machine.machineCode} · {machine.machineType}</span></span></Link>)}</div>}{incidentResults.length>0&&<div><p className="px-2 py-2 text-[10px] font-semibold uppercase tracking-wide text-slate-400">Incidents</p>{incidentResults.map(incident=><Link key={incident.id} href={`/incidents/${incident.id}`} onClick={onClose} className="flex items-center gap-3 rounded-md px-2 py-2.5 no-underline hover:bg-slate-50"><AlertTriangle size={15} className="text-amber-600"/><span className="min-w-0 flex-1"><span className="block truncate text-xs font-semibold text-slate-700">{incident.title}</span><span className="mt-0.5 block text-[10px] text-slate-400">{incident.machineName} · {incident.severity} · {incident.status}</span></span></Link>)}</div>}</div>}<p className="border-t border-slate-100 px-4 py-2 text-[10px] text-slate-400">Results are limited to the first 100 records of each resource.</p></section></div>;
}
