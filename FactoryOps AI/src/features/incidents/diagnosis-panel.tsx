"use client";

import { AlertCircle, BrainCircuit, FileText, Info, LoaderCircle } from "lucide-react";
import type { DiagnosisRecord } from "@/lib/api/incidents.api";
import type { DiagnosisProcessingStatus } from "@/types/incidents";

export function DiagnosisPanel({ diagnosis, status, loading, error, retry }: {
  diagnosis: DiagnosisRecord | null;
  status: DiagnosisProcessingStatus;
  loading: boolean;
  error: boolean;
  retry: () => void;
}) {
  return <section className="overflow-hidden rounded-lg border border-slate-200 bg-white">
    <div className="flex items-center gap-2 border-b border-slate-100 px-5 py-4">
      <BrainCircuit size={15} className="text-slate-500"/><div>
        <h2 className="text-xs font-semibold text-slate-800">AI diagnosis</h2>
        <p className="mt-0.5 text-[10px] text-slate-400">Advisory analysis · human review required</p>
      </div><span className="ml-auto rounded-full bg-slate-100 px-2 py-1 text-[10px] font-medium text-slate-600">{status.replaceAll("_", " ")}</span>
    </div>
    {loading ? <div className="flex items-center gap-2 p-5 text-xs text-slate-500"><LoaderCircle size={14} className="animate-spin"/>Loading saved diagnosis…</div>
      : error ? <div className="flex items-center gap-2 p-5 text-xs text-rose-700"><AlertCircle size={14}/>Could not load diagnosis. <button onClick={retry} className="font-semibold underline">Retry</button></div>
      : diagnosis ? <div className="space-y-4 p-5">
        <div><p className="text-xs font-semibold text-slate-800">{diagnosis.diagnosis.summary}</p><p className="mt-1 text-[10px] text-slate-400">Version {diagnosis.version} · {diagnosis.diagnosis.severity} severity · Human approval required</p></div>
        {diagnosis.diagnosis.possibleCauses.length > 0 && <Section title="Possible causes">{diagnosis.diagnosis.possibleCauses.map((cause, index) => <div key={`${cause.cause}-${index}`} className="rounded-md bg-slate-50 p-3">
          <div className="flex justify-between gap-3 text-[11px] font-semibold text-slate-700"><span>{cause.cause}</span><span className="shrink-0">{Math.round(cause.confidence * 100)}% confidence</span></div>
          <p className="mt-1 text-[11px] leading-5 text-slate-600">{cause.explanation}</p>
          {cause.supportingEvidence.map((item, i) => <p key={`s-${i}`} className="mt-1 text-[10px] leading-4 text-slate-600">Evidence: {item}</p>)}
          {cause.contradictingOrMissingEvidence.map((item, i) => <p key={`m-${i}`} className="mt-1 text-[10px] leading-4 text-amber-700">Unknown or conflicting: {item}</p>)}
          {cause.sources.map((source, i) => <Source key={`${source.evidenceId}-${i}`} source={source}/>) }
        </div>)}</Section>}
        {diagnosis.diagnosis.status === "INSUFFICIENT_EVIDENCE" && <div className="flex gap-2 rounded-md bg-amber-50 p-3 text-[11px] text-amber-800"><Info size={14} className="shrink-0"/>Evidence was insufficient to suggest a possible cause.</div>}
        {diagnosis.diagnosis.supportingEvidence.length > 0 && <Section title="Supporting evidence">{diagnosis.diagnosis.supportingEvidence.map((item, i) => <p key={i} className="text-[11px] leading-5 text-slate-600">{item}</p>)}</Section>}
        {diagnosis.diagnosis.missingInformation.length > 0 && <Section title="Missing information">{diagnosis.diagnosis.missingInformation.map((item, i) => <p key={i} className="text-[11px] leading-5 text-amber-700">{item}</p>)}</Section>}
        {diagnosis.diagnosis.recommendedChecks.length > 0 && <Section title="Recommended inspection steps">{diagnosis.diagnosis.recommendedChecks.map((item, i) => <p key={i} className="text-[11px] leading-5 text-slate-600">{item}</p>)}</Section>}
        {diagnosis.diagnosis.recommendedActions.length > 0 && <Section title="Recommended actions">{diagnosis.diagnosis.recommendedActions.map((item, i) => <p key={i} className="text-[11px] leading-5 text-slate-600">{item}</p>)}</Section>}
        {diagnosis.diagnosis.references.length > 0 && <Section title="Source documents">{diagnosis.diagnosis.references.map((source, i) => <Source key={`${source.evidenceId}-${i}`} source={source}/>)}</Section>}
      </div> : <div className="flex items-start gap-2.5 p-5">
        {status === "PENDING" || status === "PROCESSING" ? <LoaderCircle size={14} className="mt-0.5 shrink-0 animate-spin text-slate-400"/> : <Info size={14} className="mt-0.5 shrink-0 text-slate-400"/>}
        <p className="text-[11px] leading-5 text-slate-500">{status === "PENDING" ? "Waiting for the diagnosis worker." : status === "PROCESSING" ? "The diagnosis agent is analyzing verified incident context and machine documents." : status === "FAILED" ? "Diagnosis processing failed after the configured retry policy. Check the worker dead-letter queue and logs." : "No diagnosis result is saved for this incident."}</p>
      </div>}
  </section>;
}

function Source({ source }: { source: DiagnosisRecord["diagnosis"]["references"][number] }) {
  const pages = source.pageStart == null ? "" : source.pageEnd == null || source.pageEnd === source.pageStart ? ` · page ${source.pageStart}` : ` · pages ${source.pageStart}–${source.pageEnd}`;
  return <div className="mt-2 flex gap-2 text-[10px] leading-4 text-slate-500"><FileText size={13} className="mt-0.5 shrink-0"/><span>{source.title}{pages}{source.documentId ? ` · ${source.documentId}` : ""}</span></div>;
}

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return <div><h3 className="mb-2 text-[10px] font-semibold uppercase tracking-wide text-slate-400">{title}</h3><div className="space-y-1.5">{children}</div></div>;
}
