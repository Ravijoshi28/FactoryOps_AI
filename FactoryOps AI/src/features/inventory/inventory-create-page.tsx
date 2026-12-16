"use client";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ArrowLeft, LoaderCircle } from "lucide-react";
import { useInventoryMutations } from "@/features/inventory/use-inventory";
import { useAuth } from "@/features/auth/auth-provider";

const schema = z.object({
  name: z.string().trim().min(1, "Name is required.").max(150),
  partNumber: z.string().trim().min(1, "Part number is required.").max(80),
  description: z.string().max(1000),
  initialQuantity: z.coerce.number().int().min(0).max(1_000_000_000),
  minimumStockLevel: z.coerce.number().int().min(0),
});
type Values = z.output<typeof schema>;

export function InventoryCreatePage() {
  const router = useRouter();
  const {user}=useAuth();
  const canManage=["OWNER","ADMIN","MANAGER"].includes(user?.role??"");
  const mutation = useInventoryMutations().create;
  const { register, handleSubmit, formState: { errors, isSubmitting } } = useForm<z.input<typeof schema>, unknown, Values>({ resolver: zodResolver(schema), defaultValues: { name: "", partNumber: "", description: "", initialQuantity: 0, minimumStockLevel: 0 } });
  const submit = handleSubmit(async values => {
    try {
      const saved = await mutation.mutateAsync({ ...values, description: values.description.trim() || null });
      router.push(`/inventory/${saved.id}`);
    } catch { /* error shown below */ }
  });
  if(!canManage)return <div className="rounded border border-amber-200 bg-amber-50 p-5 text-xs text-amber-800">Your role cannot change inventory.</div>;
  return <div className="mx-auto max-w-2xl space-y-4"><Link href="/inventory" className="inline-flex items-center gap-1 text-[11px] text-slate-500 no-underline"><ArrowLeft size={13}/> Inventory</Link><div><h1 className="text-[22px] font-semibold text-slate-900">Add inventory item</h1><p className="mt-1 text-xs text-slate-500">Opening quantity is recorded as an inventory receipt.</p></div><form onSubmit={submit} className="rounded-lg border border-slate-200 bg-white"><div className="grid gap-4 p-5 sm:grid-cols-2">{([{name:"name",label:"Part name",type:"text"},{name:"partNumber",label:"Part number",type:"text"},{name:"initialQuantity",label:"Initial quantity",type:"number"},{name:"minimumStockLevel",label:"Minimum stock level",type:"number"}] as const).map(field=><div key={field.name}><label htmlFor={field.name} className="mb-1.5 block text-xs font-medium text-slate-700">{field.label}</label><input id={field.name} type={field.type} min={field.type==="number"?0:undefined} max={field.name==="initialQuantity"?1_000_000_000:undefined} {...register(field.name)} className="h-10 w-full rounded-md border border-slate-200 px-3 text-xs outline-none focus:border-amber-500"/>{errors[field.name]&&<p className="mt-1 text-[10px] text-rose-600">{errors[field.name]?.message}</p>}</div>)}<div className="sm:col-span-2"><label htmlFor="description" className="mb-1.5 block text-xs font-medium text-slate-700">Description</label><textarea id="description" rows={3} maxLength={1000} {...register("description")} className="w-full rounded-md border border-slate-200 p-3 text-xs outline-none focus:border-amber-500"/></div></div>{mutation.isError&&<p role="alert" className="mx-5 mb-4 text-xs text-rose-700">Could not create item: {(mutation.error as Error).message}</p>}<div className="flex justify-end gap-2 border-t border-slate-100 p-4"><Link href="/inventory" className="rounded-md border px-3 py-2 text-xs text-slate-600 no-underline">Cancel</Link><button disabled={isSubmitting||mutation.isPending} className="inline-flex items-center gap-2 rounded-md bg-[#17283d] px-4 py-2 text-xs font-semibold text-white disabled:opacity-50">{mutation.isPending&&<LoaderCircle size={14} className="animate-spin"/>}Create item</button></div></form></div>;
}


