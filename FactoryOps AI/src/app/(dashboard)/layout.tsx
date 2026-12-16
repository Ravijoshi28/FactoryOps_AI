import type { ReactNode } from "react";
import { ProtectedApp } from "@/features/auth/protected-app";
import { AppShell } from "@/components/layout/app-shell";

export default function DashboardLayout({ children }: { children: ReactNode }) {
  return <ProtectedApp><AppShell>{children}</AppShell></ProtectedApp>;
}
