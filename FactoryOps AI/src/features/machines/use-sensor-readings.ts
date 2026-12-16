"use client";

import { useQuery } from "@tanstack/react-query";
import { getSensorReadings } from "@/lib/api/monitoring.api";

export function useSensorReadings(machineId: number, enabled = true) {
  return useQuery({
    queryKey: ["sensor-readings", machineId],
    queryFn: () => getSensorReadings(machineId, { page: 0, size: 100 }),
    enabled: enabled && Number.isFinite(machineId) && machineId > 0,
    staleTime: 20_000,
    refetchInterval: 30_000,
    refetchIntervalInBackground: false,
  });
}
