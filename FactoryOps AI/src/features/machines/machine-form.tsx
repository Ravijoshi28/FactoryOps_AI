"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ArrowLeft, LoaderCircle } from "lucide-react";
import { useCreateMachine, useUpdateMachine } from "@/features/machines/use-machine-mutations";
import type { Machine, MachineStatus } from "@/types/machines";
import { useAuth } from "@/features/auth/auth-provider";

const schema = z.object({
  name: z.string().trim().min(1, "Machine name is required.").max(150),
  machineCode: z.string().trim().min(1, "Machine code is required.").max(80),
  machineType: z.string().trim().min(1, "Machine type is required.").max(100),
  manufacturer: z.string().max(120).optional(),
  modelNumber: z.string().max(120).optional(),
  installationDate: z.string().optional(),
  status: z.enum(["OPERATIONAL", "WARNING", "CRITICAL", "UNDER_MAINTENANCE", "OFFLINE"]),
});
type Values = z.infer<typeof schema>;

export function MachineForm({ machine }: { machine?: Machine }) {
  const router = useRouter();
  const { user } = useAuth();
  const canManage = ["OWNER", "ADMIN", "MANAGER"].includes(user?.role ?? "");
  const create = useCreateMachine();
  const update = useUpdateMachine(machine?.id ?? 0);
  const mutation = machine ? update : create;
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<Values>({ resolver: zodResolver(schema), defaultValues: { name: machine?.name ?? "", machineCode: machine?.machineCode ?? "", machineType: machine?.machineType ?? "", manufacturer: machine?.manufacturer ?? "", modelNumber: machine?.modelNumber ?? "", installationDate: machine?.installationDate ?? "", status: machine?.status ?? "OPERATIONAL" } });
  const submit = handleSubmit(async values => {
    try {
      const request = { ...values, installationDate: values.installationDate || null, manufacturer: values.manufacturer?.trim() || null, modelNumber: values.modelNumber?.trim() || null };
      const saved = machine ? await update.mutateAsync(request) : await create.mutateAsync(request);
      router.push(`/machines/${saved.id}`);
    } catch { /* mutation error displayed below */ }
  });
  const fields: Array<{ name: keyof Values; label: string; required?: boolean }> = [
    { name: "name", label: "Machine name", required: true },
    { name: "machineCode", label: "Machine code", required: true },
    { name: "machineType", label: "Machine type", required: true },
    { name: "manufacturer", label: "Manufacturer" },
    { name: "modelNumber", label: "Model number" },
  ];
  if (!canManage) return <div className="rounded-lg border border-amber-200 bg-amber-50 p-6 text-sm text-amber-800">Your organization role cannot manage machines.</div>;
  return <div className="mx-auto max-w-3xl space-y-5"><div><Link href={machine ? `/machines/${machine.id}` : "/machines"} className="mb-3 inline-flex items-center gap-1 text-[11px] font-medium text-slate-500 no-underline hover:text-slate-900"><ArrowLeft size={13}/> {machine ? "Back to machine" : "Back to machines"}</Link><p className="mb-2 text-[11px] text-slate-400">Workspace / Machines / {machine ? "Edit" : "Register"}</p><h1 className="text-[22px] font-semibold text-slate-900">{machine ? "Edit machine" : "Register a machine"}</h1><p className="mt-1 text-xs text-slate-500">Enter the equipment details used by your organization.</p></div><form onSubmit={submit} className="rounded-lg border border-slate-200 bg-white"><div className="grid gap-5 p-5 sm:grid-cols-2">{fields.map(field=><div key={field.name}><label htmlFor={field.name} className="mb-1.5 block text-xs font-medium text-slate-700">{field.label}{field.required && <span className="text-rose-600"> *</span>}</label><input id={field.name} {...register(field.name)} maxLength={field.name === "name" ? 150 : field.name === "machineCode" ? 80 : field.name === "machineType" ? 100 : 120} className="h-10 w-full rounded-md border border-slate-200 px-3 text-xs outline-none focus:border-amber-500"/>{errors[field.name] && <p className="mt-1 text-[10px] text-rose-600">{errors[field.name]?.message}</p>}</div>)}<div><label htmlFor="installationDate" className="mb-1.5 block text-xs font-medium text-slate-700">Installation date</label><input id="installationDate" type="date" {...register("installationDate")} className="h-10 w-full rounded-md border border-slate-200 px-3 text-xs outline-none focus:border-amber-500"/></div><div><label htmlFor="status" className="mb-1.5 block text-xs font-medium text-slate-700">Operational status</label><select id="status" {...register("status")} className="h-10 w-full rounded-md border border-slate-200 bg-white px-3 text-xs outline-none focus:border-amber-500">{(["OPERATIONAL","WARNING","CRITICAL","UNDER_MAINTENANCE","OFFLINE"] satisfies MachineStatus[]).map(status=><option key={status} value={status}>{status.replaceAll("_"," ")}</option>)}</select></div></div>{mutation.isError && <div role="alert" className="mx-5 mb-4 rounded-md border border-rose-200 bg-rose-50 px-3 py-2 text-xs text-rose-700">{(mutation.error as Error).message || "Could not save machine. Please try again."}</div>}<div className="flex justify-end gap-2 border-t border-slate-100 p-4"><Link href={machine ? `/machines/${machine.id}` : "/machines"} className="rounded-md border border-slate-200 px-3 py-2 text-xs font-medium text-slate-600 no-underline">Cancel</Link><button disabled={isSubmitting || mutation.isPending} className="inline-flex items-center gap-2 rounded-md bg-[#17283d] px-4 py-2 text-xs font-semibold text-white disabled:opacity-60">{(isSubmitting || mutation.isPending) && <LoaderCircle size={14} className="animate-spin"/>}{machine ? "Save changes" : "Register machine"}</button></div></form></div>;
}

