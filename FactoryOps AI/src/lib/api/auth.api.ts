import { authApi } from "@/lib/api/axios";
import type { AuthResponse, LoginRequest } from "@/types/auth";

export async function login(request: LoginRequest): Promise<AuthResponse> {
  const { data } = await authApi.post<AuthResponse>("/auth/login", request);
  return data;
}

export async function refreshSession(): Promise<AuthResponse> {
  const { data } = await authApi.post<AuthResponse>("/auth/refresh");
  return data;
}

export async function logout(): Promise<void> {
  await authApi.post("/auth/logout");
}
