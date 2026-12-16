"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { createMachine, replaceMachineLimits, updateMachine } from "@/lib/api/machines.api";
import type { MachineOperatingLimit, MachineRequest } from "@/types/machines";

export function useCreateMachine() {
  const client = useQueryClient();
  return useMutation({ mutationFn: createMachine, onSuccess: async machine => { await client.invalidateQueries({ queryKey: ["machines"] }); client.setQueryData(["machine", machine.id], machine); } });
}
export function useUpdateMachine(id: number) {
  const client = useQueryClient();
  return useMutation({ mutationFn: (request: MachineRequest) => updateMachine(id, request), onSuccess: async machine => { client.setQueryData(["machine", id], machine); await client.invalidateQueries({ queryKey: ["machines"] }); } });
}
export function useReplaceMachineLimits(id: number) {
  const client = useQueryClient();
  return useMutation({ mutationFn: (limits: MachineOperatingLimit[]) => replaceMachineLimits(id, limits), onSuccess: machine => { client.setQueryData(["machine", id], machine); } });
}
