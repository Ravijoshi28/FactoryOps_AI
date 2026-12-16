import { api } from "@/lib/api/axios";
import type { Page } from "@/types/machines";

export type StockMovementType = "RECEIPT" | "ISSUE";
export type InventoryItem = { id: number; name: string; partNumber: string; description: string | null; availableQuantity: number; minimumStockLevel: number; lowStock: boolean; createdAt: string; updatedAt: string };
export type InventoryTransaction = { id: number; inventoryItemId: number; type: StockMovementType; quantityDelta: number; balanceAfter: number; reason: string; actorUserId: number; occurredAt: string };
export type InventoryCreateRequest = { name: string; partNumber: string; description: string | null; initialQuantity: number; minimumStockLevel: number };
export type InventoryUpdateRequest = { name: string; partNumber: string; description: string | null; minimumStockLevel: number };
export async function getInventoryItems(page=0,size=20) { return (await api.get<Page<InventoryItem>>("/inventory-items",{params:{page,size,sort:"name,asc"}})).data; }
export async function getInventoryItem(id:number) { return (await api.get<InventoryItem>(`/inventory-items/${id}`)).data; }
export async function createInventoryItem(request:InventoryCreateRequest) { return (await api.post<InventoryItem>("/inventory-items",request)).data; }
export async function updateInventoryItem(id:number,request:InventoryUpdateRequest) { return (await api.put<InventoryItem>(`/inventory-items/${id}`,request)).data; }
export async function moveInventoryStock(id:number,request:{type:StockMovementType;quantity:number;reason:string}) { return (await api.post<InventoryTransaction>(`/inventory-items/${id}/transactions`,request)).data; }
export async function getInventoryTransactions(id:number,page=0,size=20) { return (await api.get<Page<InventoryTransaction>>(`/inventory-items/${id}/transactions`,{params:{page,size,sort:"occurredAt,desc"}})).data; }
