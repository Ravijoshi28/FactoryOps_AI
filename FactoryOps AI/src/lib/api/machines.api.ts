import { api } from "@/lib/api/axios";
import type { Machine, MachineCreateRequest, MachineOperatingLimit, MachineUpdateRequest, Page } from "@/types/machines";

export async function getMachines(params: { page?: number; size?: number } = {}) {
  const { data } = await api.get<Page<Machine>>("/machines", { params });
  return data;
}
export async function getMachine(id: number) {
  const { data } = await api.get<Machine>(`/machines/${id}`);
  return data;
}
export async function createMachine(request: MachineCreateRequest) {
  const { data } = await api.post<Machine>("/machines", request);
  return data;
}
export async function updateMachine(id: number, request: MachineUpdateRequest) {
  const { data } = await api.put<Machine>(`/machines/${id}`, request);
  return data;
}
export async function replaceMachineLimits(id: number, limits: MachineOperatingLimit[]) {
  const { data } = await api.put<Machine>(`/machines/${id}/operating-limits`, limits);
  return data;
}
