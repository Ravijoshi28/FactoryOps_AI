"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { createInventoryItem, getInventoryItem, getInventoryItems, getInventoryTransactions, moveInventoryStock, updateInventoryItem } from "@/lib/api/inventory.api";

export function useInventory(page = 0, size = 20) {
  return useQuery({ queryKey: ["inventory", page, size], queryFn: () => getInventoryItems(page, size), staleTime: 30_000 });
}
export function useInventoryItem(id: number) {
  return useQuery({ queryKey: ["inventory-item", id], queryFn: () => getInventoryItem(id), enabled: id > 0 });
}
export function useInventoryTransactions(id: number, page = 0) {
  return useQuery({ queryKey: ["inventory-transactions", id, page], queryFn: () => getInventoryTransactions(id, page), enabled: id > 0 });
}
export function useInventoryMutations(id?: number) {
  const client = useQueryClient();
  const refresh = async (itemId?: number) => {
    await client.invalidateQueries({ queryKey: ["inventory"] });
    await client.invalidateQueries({ queryKey: ["overview-summary"] });
    if (itemId) {
      await client.invalidateQueries({ queryKey: ["inventory-item", itemId] });
      await client.invalidateQueries({ queryKey: ["inventory-transactions", itemId] });
    }
  };
  return {
    create: useMutation({ mutationFn: createInventoryItem, onSuccess: () => refresh() }),
    update: useMutation({ mutationFn: (request: Parameters<typeof updateInventoryItem>[1]) => updateInventoryItem(id!, request), onSuccess: () => refresh(id) }),
    move: useMutation({ mutationFn: (request: Parameters<typeof moveInventoryStock>[1]) => moveInventoryStock(id!, request), onSuccess: () => refresh(id) }),
  };
}
