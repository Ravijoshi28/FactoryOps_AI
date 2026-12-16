import { api } from "@/lib/api/axios";
import type { Page } from "@/types/machines";

export type MaintenanceType = "PREVENTIVE" | "CORRECTIVE" | "INSPECTION" | "EMERGENCY" | "OTHER";
export type MaintenanceRecord = { id: number; machineId: number; incidentId: number | null; description: string; maintenanceType: MaintenanceType; performedByUserId: number; performedByName: string; performedAt: string; remarks: string | null };
export type MaintenanceCreateRequest = { machineId: number; incidentId: number | null; description: string; maintenanceType: MaintenanceType; performedByUserId: number | null; performedAt: string | null; remarks: string | null };
export async function getMachineMaintenance(machineId: number, page = 0, size = 20) { return (await api.get<Page<MaintenanceRecord>>(`/machines/${machineId}/maintenance-records`,{params:{page,size,sort:"performedAt,desc"}})).data; }
export async function createMaintenance(request: MaintenanceCreateRequest) { return (await api.post<MaintenanceRecord>("/maintenance-records",request)).data; }
