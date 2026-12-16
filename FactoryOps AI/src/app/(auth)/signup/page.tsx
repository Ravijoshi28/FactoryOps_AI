"use client";

import Link from "next/link";
import { useEffect } from "react";
import { useRouter } from "next/navigation";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Factory, LoaderCircle, ShieldCheck } from "lucide-react";
import { useAuth } from "@/features/auth/auth-provider";
import { registerOrganization } from "@/lib/api/organization.api";
import { Suspense } from "react";

const schema = z.object({
  organizationName: z.string().trim().min(1, "Organization name is required.").max(150),
  industry: z.string().max(120),
  address: z.string().max(500),
  ownerName: z.string().trim().min(1, "Your name is required.").max(120),
  ownerEmail: z.string().trim().email("Enter a valid email address.").max(254),
  ownerPassword: z.string().min(12, "Use at least 12 characters.").max(72, "Password cannot exceed 72 characters."),
  confirmPassword: z.string(),
}).refine(value => value.ownerPassword === value.confirmPassword, {
  message: "Passwords do not match.",
  path: ["confirmPassword"],
});
type Values = z.output<typeof schema>;

function SignupForm() {
  const { signIn, status } = useAuth();
  const router = useRouter();
  const { register, handleSubmit, setError, formState: { errors, isSubmitting } } = useForm<z.input<typeof schema>, unknown, Values>({
    resolver: zodResolver(schema),
    defaultValues: { organizationName: "", industry: "", address: "", ownerName: "", ownerEmail: "", ownerPassword: "", confirmPassword: "" },
  });

  useEffect(() => {
    if (status === "authenticated") router.replace("/overview");
  }, [status, router]);

  const submit = handleSubmit(async values => {
    const email = values.ownerEmail.trim().toLowerCase();
    try {
      await registerOrganization({
        organizationName: values.organizationName.trim(),
        industry: values.industry.trim() || null,
        address: values.address.trim() || null,
        ownerName: values.ownerName.trim(),
        ownerEmail: email,
        ownerPassword: values.ownerPassword,
      });
      try {
        await signIn({ email, password: values.ownerPassword });
        router.replace("/overview");
      } catch {
        router.replace(`/login?registered=1&email=${encodeURIComponent(email)}`);
      }
    } catch (error) {
      const response = error as { response?: { data?: { message?: string; detail?: string } } };
      setError("root", { message: response.response?.data?.message ?? response.response?.data?.detail ?? "Could not create your organization. Check your connection and try again." });
    }
  });

  return (
    <div className="grid min-h-screen bg-white lg:grid-cols-[.9fr_1.1fr]">
      <section className="relative hidden flex-col justify-between overflow-hidden bg-[#101d2e] p-12 text-white lg:flex">
        <div className="absolute -right-32 -top-32 h-[520px] w-[520px] rounded-full border border-white/[.06]" />
        <Link href="/signup" className="relative z-10 flex items-center gap-3 text-white no-underline">
          <span className="grid h-10 w-10 place-items-center rounded-xl bg-[#f0a43a] text-[#142235]"><Factory size={22} /></span>
          <span className="text-sm font-bold tracking-wide">FACTORY<span className="text-[#f0a43a]">OPS</span></span>
        </Link>
        <div className="relative z-10 max-w-lg pb-8">
          <div className="mb-5 flex items-center gap-2 text-[10px] font-semibold tracking-[.19em] text-[#f0a43a]"><span className="h-px w-7 bg-[#f0a43a]" />GET STARTED</div>
          <h1 className="text-[36px] font-semibold leading-tight tracking-[-.035em]">Bring your factory<br />operations together.</h1>
          <p className="mt-5 max-w-md text-sm leading-6 text-slate-400">Create your organization workspace and start managing equipment, maintenance, and work orders.</p>
          <div className="mt-8 flex items-center gap-3 rounded-lg border border-white/10 bg-white/[.04] p-4"><ShieldCheck size={18} className="text-[#f0a43a]" /><p className="text-xs text-slate-300">Your account will be created as the organization owner.</p></div>
        </div>
        <p className="relative z-10 text-[10px] text-slate-500">© 2026 FactoryOps AI</p>
      </section>
      <section className="flex items-center justify-center px-5 py-10">
        <div className="w-full max-w-[520px]">
          <div className="mb-7 flex items-center gap-3 lg:hidden"><span className="grid h-10 w-10 place-items-center rounded-xl bg-[#f0a43a] text-[#142235]"><Factory size={22} /></span><span className="text-sm font-bold tracking-wide text-slate-800">FACTORY<span className="text-[#cf8627]">OPS</span></span></div>
          <p className="text-[11px] font-semibold uppercase tracking-[.16em] text-[#b87816]">Create your workspace</p>
          <h2 className="mt-2 text-[25px] font-semibold tracking-tight text-slate-900">Sign up for FactoryOps</h2>
          <p className="mt-1 text-[12px] text-slate-500">Set up your organization and owner account.</p>
          <form onSubmit={submit} noValidate className="mt-6 space-y-4">
            <Field label="Organization name" id="organizationName" error={errors.organizationName?.message}><input id="organizationName" autoComplete="organization" maxLength={150} {...register("organizationName")} className={inputClass} /></Field>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Industry (optional)" id="industry"><input id="industry" maxLength={120} {...register("industry")} className={inputClass} /></Field>
              <Field label="Address (optional)" id="address"><input id="address" maxLength={500} {...register("address")} className={inputClass} /></Field>
            </div>
            <div className="border-t border-slate-100 pt-4">
              <h3 className="mb-3 text-xs font-semibold text-slate-800">Owner account</h3>
              <div className="grid gap-4 sm:grid-cols-2">
                <Field label="Full name" id="ownerName" error={errors.ownerName?.message}><input id="ownerName" autoComplete="name" maxLength={120} {...register("ownerName")} className={inputClass} /></Field>
                <Field label="Work email" id="ownerEmail" error={errors.ownerEmail?.message}><input id="ownerEmail" type="email" autoComplete="email" maxLength={254} {...register("ownerEmail")} className={inputClass} /></Field>
                <Field label="Password" id="ownerPassword" error={errors.ownerPassword?.message}><input id="ownerPassword" type="password" autoComplete="new-password" maxLength={72} {...register("ownerPassword")} className={inputClass} /></Field>
                <Field label="Confirm password" id="confirmPassword" error={errors.confirmPassword?.message}><input id="confirmPassword" type="password" autoComplete="new-password" maxLength={72} {...register("confirmPassword")} className={inputClass} /></Field>
              </div>
            </div>
            {errors.root && <div role="alert" className="rounded border border-rose-200 bg-rose-50 px-3 py-2.5 text-xs text-rose-700">{errors.root.message}</div>}
            {status === "loading" && <p role="status" className="text-[10px] text-slate-400">Checking your session…</p>}
            <button disabled={isSubmitting || status !== "unauthenticated"} className="flex h-10 w-full items-center justify-center gap-2 rounded bg-[#17283d] text-xs font-semibold text-white hover:bg-[#223953] disabled:opacity-50">
              {(isSubmitting || status === "loading") && <LoaderCircle size={14} className="animate-spin" />}Create organization
            </button>
          </form>
          <p className="mt-5 text-center text-[11px] text-slate-500">Already have an account? <Link href="/login" className="font-semibold text-blue-700 no-underline">Sign in</Link></p>
        </div>
      </section>
    </div>
  );
}

export default function SignupPage() {
  return <Suspense fallback={<div className="grid min-h-screen place-items-center text-sm text-slate-500">Loading signup…</div>}><SignupForm /></Suspense>;
}

const inputClass = "h-10 w-full rounded border border-slate-200 px-3 text-xs outline-none focus:border-amber-500";
function Field({ label, id, error, children }: { label: string; id: string; error?: string; children: React.ReactNode }) {
  return <div><label htmlFor={id} className="mb-1.5 block text-[11px] font-medium text-slate-700">{label}</label>{children}{error && <p className="mt-1 text-[10px] text-rose-600">{error}</p>}</div>;
}
