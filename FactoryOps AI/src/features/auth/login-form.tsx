"use client";

import Link from "next/link";
import { useEffect } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Factory, LoaderCircle, ShieldCheck } from "lucide-react";
import { useAuth } from "@/features/auth/auth-provider";

const schema = z.object({ email: z.string().email("Enter a valid email address."), password: z.string().min(1, "Enter your password.") });
type FormValues = z.infer<typeof schema>;

export function LoginForm() {
  const { signIn, status } = useAuth();
  const router = useRouter();
  const params = useSearchParams();
  const registered = params.get("registered") === "1";
  const { register, handleSubmit, setError, setValue, formState: { errors, isSubmitting } } = useForm<FormValues>({ resolver: zodResolver(schema), defaultValues: { email: params.get("email") ?? "", password: "" } });
  useEffect(() => { if (registered && params.get("email")) setValue("email", params.get("email") ?? ""); }, [registered, params, setValue]);
  useEffect(() => { if (status === "authenticated") router.replace(params.get("next") || "/overview"); }, [status, router, params]);
  const submit = handleSubmit(async values => {
    try { await signIn(values); router.replace(params.get("next") || "/overview"); }
    catch (error) {
      const candidate = error as { response?: { data?: { message?: string } } };
      setError("root", { message: candidate.response?.data?.message ?? "Sign in failed. Check your connection and try again." });
    }
  });
  return <div className="grid min-h-screen bg-white lg:grid-cols-[1.05fr_.95fr]">
    <section className="relative hidden flex-col justify-between overflow-hidden bg-[#101d2e] p-12 text-white lg:flex"><div className="absolute -right-32 -top-32 h-[520px] w-[520px] rounded-full border border-white/[.06]"/><div className="absolute -right-20 -top-20 h-[400px] w-[400px] rounded-full border border-white/[.06]"/><Link href="/login" className="relative z-10 flex items-center gap-3 text-white no-underline"><span className="grid h-10 w-10 place-items-center rounded-xl bg-[#f0a43a] text-[#142235]"><Factory size={22}/></span><span className="text-sm font-bold tracking-wide">FACTORY<span className="text-[#f0a43a]">OPS</span></span></Link><div className="relative z-10 max-w-lg pb-8"><div className="mb-5 flex items-center gap-2 text-[10px] font-semibold tracking-[.19em] text-[#f0a43a]"><span className="h-px w-7 bg-[#f0a43a]"/>OPERATIONS INTELLIGENCE</div><h1 className="text-[38px] font-semibold leading-[1.2] tracking-[-.035em]">Keep your operation<br/>running at its best.</h1><p className="mt-5 max-w-md text-sm leading-6 text-slate-400">A clearer view of equipment health, maintenance priorities, and the people keeping your facility moving.</p><div className="mt-9 flex items-center gap-3 rounded-lg border border-white/10 bg-white/[.04] p-4"><ShieldCheck size={18} className="text-[#f0a43a]"/><p className="text-xs text-slate-300">Secure access for your organization</p></div></div><p className="relative z-10 text-[10px] text-slate-500">© 2026 FactoryOps AI</p></section>
    <section className="flex items-center justify-center px-5 py-12"><div className="w-full max-w-[390px]"><div className="mb-9 flex items-center gap-3 lg:hidden"><span className="grid h-10 w-10 place-items-center rounded-xl bg-[#f0a43a] text-[#142235]"><Factory size={22}/></span><span className="text-sm font-bold tracking-wide text-slate-800">FACTORY<span className="text-[#cf8627]">OPS</span></span></div><p className="text-[11px] font-semibold uppercase tracking-[.16em] text-[#b87816]">Welcome back</p><h2 className="mt-2 text-[26px] font-semibold tracking-tight text-slate-900">Sign in to FactoryOps</h2><p className="mt-2 text-[13px] text-slate-500">Enter your work account details to continue.</p>{registered&&<div role="status" className="mt-4 rounded-md border border-emerald-200 bg-emerald-50 px-3 py-2.5 text-xs text-emerald-800">Your organization account was created. Sign in to continue.</div>}<form onSubmit={submit} className="mt-8 space-y-5" noValidate><div><label htmlFor="email" className="mb-2 block text-xs font-medium text-slate-700">Work email</label><input id="email" type="email" autoComplete="username" placeholder="you@company.com" {...register("email")} className="h-11 w-full rounded-md border border-slate-200 px-3 text-sm outline-none transition placeholder:text-slate-300 focus:border-[#d99a3d] focus:ring-2 focus:ring-[#d99a3d]/15"/>{errors.email && <p className="mt-1.5 text-[11px] text-rose-600">{errors.email.message}</p>}</div><div><div className="mb-2 flex items-center justify-between"><label htmlFor="password" className="text-xs font-medium text-slate-700">Password</label></div><input id="password" type="password" autoComplete="current-password" placeholder="Enter your password" {...register("password")} className="h-11 w-full rounded-md border border-slate-200 px-3 text-sm outline-none transition placeholder:text-slate-300 focus:border-[#d99a3d] focus:ring-2 focus:ring-[#d99a3d]/15"/>{errors.password && <p className="mt-1.5 text-[11px] text-rose-600">{errors.password.message}</p>}</div>{errors.root && <div role="alert" className="rounded-md border border-rose-200 bg-rose-50 px-3 py-2.5 text-xs text-rose-700">{errors.root.message}</div>}<button disabled={isSubmitting} className="flex h-11 w-full items-center justify-center gap-2 rounded-md bg-[#17283d] text-sm font-semibold text-white transition hover:bg-[#223953] disabled:cursor-not-allowed disabled:opacity-60">{isSubmitting && <LoaderCircle size={16} className="animate-spin"/>}Sign in</button></form><p className="mt-7 text-center text-[11px] leading-5 text-slate-500">New to FactoryOps? <Link href="/signup" className="font-semibold text-blue-700 no-underline">Create an organization account</Link></p><div className="mt-8 border-t border-slate-100 pt-5 text-center"><span className="text-[10px] text-slate-400">Protected by organization authentication</span></div></div></section>
  </div>;
}

