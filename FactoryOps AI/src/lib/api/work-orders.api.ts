import { api } from "@/lib/api/axios";
import type { Page } from "@/types/machines";

export type WorkOrderStatus = "PENDING" | "APPROVED" | "ASSIGNED" | "IN_PROGRESS" | "COMPLETED" | "CANCELLED";
export type WorkOrderPriority = "LOW" | "MEDIUM" | "HIGH" | "CRITICAL";
export type WorkOrderPart = { inventoryItemId: number; name: string; partNumber: string; quantityRequired: number; availableQuantity: number; available: boolean };
export type WorkOrder = { id: number; incidentId: number; machineId: number; machineName: string; machineCode: string; assignedTechnicianId: number | null; assignedTechnicianName: string | null; description: string; priority: WorkOrderPriority; status: WorkOrderStatus; scheduledAt: string | null; completedAt: string | null; cancellationReason: string | null; requiredParts: WorkOrderPart[]; createdAt: string; updatedAt: string };
export type WorkOrderPartRequest = { inventoryItemId: number; quantityRequired: number };
export type WorkOrderCreateRequest = { incidentId: number; description: string; priority: WorkOrderPriority; scheduledAt: string | null; requiredParts: WorkOrderPartRequest[] };
export type WorkOrderListParams = { page?: number; size?: number; sort?: string; incidentId?: number; machineId?: number };
export async function getWorkOrders(params: WorkOrderListParams = {}) { return (await api.get<Page<WorkOrder>>("/work-orders",{params})).data; }
export async function getWorkOrder(id: number) { return (await api.get<WorkOrder>(`/work-orders/${id}`)).data; }
export async function createWorkOrder(request: WorkOrderCreateRequest) { return (await api.post<WorkOrder>("/work-orders",request)).data; }
export async function updateWorkOrderApproval(id: number, approved: boolean, rejectionReason?: string) { return (await api.patch<WorkOrder>(`/work-orders/${id}/approval`,{approved,rejectionReason})).data; }
export async function assignWorkOrder(id: number, technicianId: number) { return (await api.patch<WorkOrder>(`/work-orders/${id}/assignment`,{technicianId})).data; }
export async function updateWorkOrderStatus(id: number, status: WorkOrderStatus, cancellationReason?: string) { return (await api.patch<WorkOrder>(`/work-orders/${id}/status`,{status,cancellationReason})).data; }
