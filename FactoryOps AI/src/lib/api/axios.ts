import axios, { AxiosError, InternalAxiosRequestConfig } from "axios";
import type { AuthResponse } from "@/types/auth";

const baseURL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api/v1";
const requestTimeoutMs = 10_000;

export const api = axios.create({ baseURL, timeout: requestTimeoutMs, withCredentials: true, headers: { "Content-Type": "application/json" } });
export const authApi = axios.create({ baseURL, timeout: requestTimeoutMs, withCredentials: true, headers: { "Content-Type": "application/json" } });

let accessToken: string | null = null;
let refreshPromise: Promise<AuthResponse | null> | null = null;
let onSessionExpired: (() => void) | null = null;
let onTokenRefreshed: ((response: AuthResponse) => void) | null = null;

export function setAccessToken(token: string | null) { accessToken = token; }
export function registerSessionHandlers(handlers: { expired: () => void; refreshed: (response: AuthResponse) => void }) {
  onSessionExpired = handlers.expired;
  onTokenRefreshed = handlers.refreshed;
  return () => { onSessionExpired = null; onTokenRefreshed = null; };
}

api.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  if (accessToken) config.headers.Authorization = `Bearer ${accessToken}`;
  return config;
});

authApi.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  if (accessToken) config.headers.Authorization = `Bearer ${accessToken}`;
  return config;
});

api.interceptors.response.use(response => response, async (error: AxiosError) => {
  const original = error.config as (InternalAxiosRequestConfig & { _retried?: boolean }) | undefined;
  const status = error.response?.status;
  if ((status !== 401 && status !== 403) || !original || original._retried || original.url?.includes("/auth/")) {
    return Promise.reject(error);
  }
  original._retried = true;
  try {
    if (!refreshPromise) {
      refreshPromise = authApi.post<AuthResponse>("/auth/refresh").then(({ data }) => data).catch(() => null).finally(() => { refreshPromise = null; });
    }
    const refreshed = await refreshPromise;
    if (!refreshed) {
      setAccessToken(null);
      onSessionExpired?.();
      return Promise.reject(error);
    }
    setAccessToken(refreshed.accessToken);
    onTokenRefreshed?.(refreshed);
    original.headers.Authorization = `Bearer ${refreshed.accessToken}`;
    return api(original);
  } catch (refreshError) {
    setAccessToken(null);
    onSessionExpired?.();
    return Promise.reject(refreshError);
  }
});
