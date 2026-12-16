"use client";

import { useQuery } from "@tanstack/react-query";
import { getMachine, getMachines } from "@/lib/api/machines.api";

export function useMachines(page = 0, size = 100) {
  return useQuery({ queryKey: ["machines", page, size], queryFn: () => getMachines({ page, size }), staleTime: 30_000 });
}
export function useMachine(id: number) {
  return useQuery({ queryKey: ["machine", id], queryFn: () => getMachine(id), enabled: Number.isFinite(id), staleTime: 30_000 });
}
