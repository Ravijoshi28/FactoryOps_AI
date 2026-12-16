"use client";

import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { login as loginRequest, logout as logoutRequest, refreshSession } from "@/lib/api/auth.api";
import { registerSessionHandlers, setAccessToken } from "@/lib/api/axios";
import type { AuthUser, LoginRequest } from "@/types/auth";

type AuthStatus = "loading" | "authenticated" | "unauthenticated";
type AuthContextValue = { user: AuthUser | null; status: AuthStatus; signIn: (request: LoginRequest) => Promise<void>; signOut: () => Promise<void> };
const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [status, setStatus] = useState<AuthStatus>("loading");
  const router = useRouter();
  const clearSession = useCallback(() => {
    setAccessToken(null);
    setUser(null);
    setStatus("unauthenticated");
  }, []);
  const saveSession = useCallback((response: { accessToken: string; user: AuthUser }) => {
    setAccessToken(response.accessToken);
    setUser(response.user);
    setStatus("authenticated");
  }, []);

  useEffect(() => registerSessionHandlers({ expired: clearSession, refreshed: saveSession }), [clearSession, saveSession]);
  useEffect(() => {
    let active = true;
    const restoreSession = async () => {
      try {
        const response = await refreshSession();
        if (active) saveSession(response);
      } catch {
        if (active) clearSession();
      }
    };
    void restoreSession();
    return () => { active = false; };
  }, [clearSession, saveSession]);

  const signIn = useCallback(async (request: LoginRequest) => saveSession(await loginRequest(request)), [saveSession]);
  const signOut = useCallback(async () => {
    try { await logoutRequest(); } finally { clearSession(); router.replace("/login"); }
  }, [clearSession, router]);
  const value = useMemo(() => ({ user, status, signIn, signOut }), [user, status, signIn, signOut]);
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) throw new Error("useAuth must be used inside AuthProvider");
  return context;
}
