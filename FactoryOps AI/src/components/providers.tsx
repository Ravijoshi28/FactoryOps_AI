"use client";

import type { ReactNode } from "react";
import { AuthProvider } from "@/features/auth/auth-provider";
import { QueryProvider } from "@/components/query-provider";

export function Providers({ children }: { children: ReactNode }) {
  return <QueryProvider><AuthProvider>{children}</AuthProvider></QueryProvider>;
}
