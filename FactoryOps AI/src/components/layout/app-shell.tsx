"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { useState, type ReactNode } from "react";
import { useAuth } from "@/features/auth/auth-provider";
import { useOrganization } from "@/features/organization/use-organization";
import { GlobalSearch } from "@/components/layout/global-search";
import {
  Activity, AlertTriangle, Boxes, Building2, CalendarClock, ChevronDown,
  Factory, LayoutDashboard, LogOut, Menu, Search, Settings2, Users2, X,
  ClipboardList, Bell,
} from "lucide-react";

const sections = [
  { label: "WORKSPACE", items: [
    { label: "Overview", href: "/overview", icon: LayoutDashboard },
    { label: "Machines", href: "/machines", icon: Factory },
    { label: "Monitoring", href: "/monitoring", icon: Activity },
    { label: "Incidents", href: "/incidents", icon: AlertTriangle },
  ] },
  { label: "MAINTENANCE", items: [
    { label: "Maintenance", href: "/maintenance", icon: CalendarClock },
    { label: "Work orders", href: "/work-orders", icon: ClipboardList },
    { label: "Inventory", href: "/inventory", icon: Boxes },
    { label: "Technicians", href: "/technicians", icon: Users2 },
  ] },
];

function SidebarContents({ onNavigate }: { onNavigate?: () => void }) {
  const pathname = usePathname();
  const { user, signOut } = useAuth();
  const organization = useOrganization();
  return <>
    <Link href="/overview" onClick={onNavigate} className="flex h-[76px] items-center gap-3 border-b border-white/10 px-5 no-underline">
      <span className="grid h-10 w-10 place-items-center rounded-xl bg-[#f0a43a] text-[#142235]"><Factory size={22} strokeWidth={2.2} /></span>
      <span className="leading-tight"><span className="block text-[15px] font-bold tracking-wide text-white">FACTORY<span className="text-[#f0a43a]">OPS</span></span><span className="mt-1 block text-[10px] tracking-[.19em] text-slate-400">INTELLIGENCE</span></span>
    </Link>
    <div className="mx-3 mt-4 rounded-lg border border-white/10 bg-white/[.04] p-3">
      <div className="flex items-center gap-2.5"><span className="grid h-8 w-8 place-items-center rounded-md bg-[#263a52] text-[#e9ae5b]"><Building2 size={16}/></span><span className="min-w-0 flex-1"><span className="block truncate text-xs font-semibold text-slate-100">{organization.data?.name ?? `Organization ${user?.organizationId ?? "—"}`}</span><span className="mt-0.5 block text-[10px] text-slate-400">Current workspace</span></span></div>
    </div>
    <nav className="mt-6 flex-1 px-3" aria-label="Main navigation">
      {sections.map(section => <div key={section.label} className="mb-6"><p className="mb-2 px-3 text-[9px] font-bold tracking-[.18em] text-slate-500">{section.label}</p><div className="space-y-1">{section.items.map(({label,href,icon:Icon}) => { const active = pathname === href || (href !== "/overview" && pathname.startsWith(href)); return <Link key={href} href={href} onClick={onNavigate} aria-current={active ? "page" : undefined} className={`group flex h-10 items-center gap-3 rounded-md px-3 text-[13px] no-underline transition-colors ${active ? "bg-[#263a52] font-semibold text-white" : "text-slate-400 hover:bg-white/[.06] hover:text-slate-100"}`}><Icon size={17} strokeWidth={active ? 2.1 : 1.8} className={active ? "text-[#f0a43a]" : "text-slate-500 group-hover:text-slate-300"}/>{label}{active && <span className="ml-auto h-1.5 w-1.5 rounded-full bg-[#f0a43a]"/>}</Link>})}</div></div>)}
      <div className="mb-6"><p className="mb-2 px-3 text-[9px] font-bold tracking-[.18em] text-slate-500">ADMINISTRATION</p><Link href="/settings" onClick={onNavigate} aria-current={pathname.startsWith("/settings") ? "page" : undefined} className="flex h-10 items-center gap-3 rounded-md px-3 text-[13px] text-slate-400 no-underline transition-colors hover:bg-white/[.06] hover:text-slate-100"><Settings2 size={17}/>Organization settings</Link></div>
    </nav>
    <div className="border-t border-white/10 p-3"><div className="flex items-center gap-2.5 rounded-md p-2"><span className="grid h-8 w-8 place-items-center rounded-full bg-[#38506a] text-[11px] font-bold text-white">{(user?.email ?? "U").slice(0, 1).toUpperCase()}</span><span className="min-w-0 flex-1"><span className="block truncate text-xs font-medium text-slate-200">{user?.email}</span><span className="mt-0.5 block text-[10px] text-slate-500">{user?.role}</span></span><button aria-label="Sign out" onClick={() => void signOut()} className="rounded p-1 text-slate-500 hover:text-white"><LogOut size={15}/></button></div></div>
  </>;
}

export function AppShell({ children }: { children: ReactNode }) {
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [searchOpen, setSearchOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const pathname = usePathname();
  const activeTitle = sections.flatMap(s=>s.items).find(i=>pathname.startsWith(i.href))?.label ?? "Organization settings";
  const { user, signOut } = useAuth();
  const organization = useOrganization();
  return <div className="min-h-screen">
    <aside className="fixed inset-y-0 left-0 z-30 hidden w-[248px] flex-col bg-[#101d2e] lg:flex"><SidebarContents/></aside>
    {drawerOpen && <div className="fixed inset-0 z-50 lg:hidden"><button aria-label="Close navigation" className="absolute inset-0 bg-black/50" onClick={()=>setDrawerOpen(false)}/><aside className="relative flex h-full w-[280px] flex-col bg-[#101d2e]"><button aria-label="Close menu" onClick={()=>setDrawerOpen(false)} className="absolute right-3 top-5 z-10 text-slate-400"><X size={20}/></button><SidebarContents onNavigate={()=>setDrawerOpen(false)}/></aside></div>}
    <div className="min-h-screen lg:pl-[248px]"><header className="sticky top-0 z-20 flex h-[66px] items-center justify-between border-b border-[#e5e8ed] bg-white/95 px-4 backdrop-blur sm:px-7"><div className="flex items-center gap-3"><button aria-label="Open navigation" className="rounded-md p-2 text-slate-600 hover:bg-slate-100 lg:hidden" onClick={()=>setDrawerOpen(true)}><Menu size={19}/></button><div className="hidden items-center gap-2 text-xs text-slate-400 sm:flex"><span>Operations</span><span>/</span><span className="font-medium text-slate-700">{activeTitle}</span></div><span className="text-sm font-semibold text-slate-800 sm:hidden">{activeTitle}</span></div><div className="flex items-center gap-2 sm:gap-4"><button aria-label="Search machines and incidents" onClick={()=>setSearchOpen(true)} className="rounded-md p-2 text-slate-500 hover:bg-slate-100"><Search size={17}/></button><span className="hidden h-5 w-px bg-slate-200 sm:block"/><button type="button" aria-label="Notifications unavailable" title="Notifications are not available from the backend" disabled className="cursor-not-allowed rounded-md p-2 text-slate-300"><Bell size={18}/></button><span className="hidden h-7 w-px bg-slate-200 sm:block"/><div className="relative"><button aria-label="Open account menu" aria-expanded={profileOpen} onClick={()=>setProfileOpen(open=>!open)} className="flex items-center gap-2 rounded-md p-1 hover:bg-slate-100"><span className="grid h-8 w-8 place-items-center rounded-full bg-[#e9edf2] text-[11px] font-bold text-slate-700">{(user?.email ?? "U").slice(0, 1).toUpperCase()}</span><span className="hidden text-left md:block"><span className="block max-w-[150px] truncate text-xs font-semibold text-slate-700">{user?.email}</span><span className="block text-[10px] text-slate-400">{organization.data?.name ?? `Organization ${user?.organizationId}`}</span></span><ChevronDown size={14} className="hidden text-slate-400 md:block"/></button>{profileOpen&&<><button aria-label="Close account menu" className="fixed inset-0 z-30 cursor-default" onClick={()=>setProfileOpen(false)}/><div className="absolute right-0 z-40 mt-2 w-56 rounded-lg border border-slate-200 bg-white p-2 shadow-xl"><div className="border-b border-slate-100 px-3 py-2"><p className="truncate text-xs font-semibold text-slate-800">{user?.email}</p><p className="mt-1 text-[10px] text-slate-500">{user?.role} · Organization {user?.organizationId}</p></div><Link href="/settings" onClick={()=>setProfileOpen(false)} className="mt-1 block rounded px-3 py-2 text-xs text-slate-700 no-underline hover:bg-slate-50">Organization settings</Link><button onClick={()=>void signOut()} className="flex w-full items-center gap-2 rounded px-3 py-2 text-xs text-rose-700 hover:bg-rose-50"><LogOut size={14}/>Sign out</button></div></>}</div></div></header><main className="mx-auto w-full max-w-[1600px] p-4 sm:p-7 lg:p-9">{children}</main></div>
    <GlobalSearch open={searchOpen} onClose={()=>setSearchOpen(false)}/>
  </div>;
}
