"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api/axios";
import type { Page } from "@/types/machines";
import type { Incident, InventoryItem, WorkOrder } from "@/lib/api/dashboard.api";
import type { Machine } from "@/types/machines";
import type { MaintenanceRecord } from "@/types/maintenance";
import type { SensorReading } from "@/types/monitoring";
import type { OverviewData } from "@/types/overview";

export function useOverviewData() {
  return useQuery<OverviewData>({
    queryKey: ["overview-summary"],
    queryFn: async () => {
      const [machines, incidents, orders, inventory] = await Promise.all([
        api.get<Page<Machine>>("/machines", { params: { page: 0, size: 100 } }),
        api.get<Page<Incident>>("/incidents", { params: { page: 0, size: 100, sort: "detectedAt,desc" } }),
        api.get<Page<WorkOrder>>("/work-orders", { params: { page: 0, size: 100, sort: "createdAt,desc" } }),
        api.get<Page<InventoryItem>>("/inventory-items", { params: { page: 0, size: 100, sort: "name,asc" } }),
      ]);
      const sampledMachines = machines.data.content.slice(0, 5);
      const [sensorReadings, maintenance] = await Promise.all([
        Promise.all(sampledMachines.map(async machine => ({ machine, readings: (await api.get<Page<SensorReading>>(`/machines/${machine.id}/sensor-readings`, { params: { page: 0, size: 50, sort: "recordedAt,desc" } })).data }))),
        Promise.all(sampledMachines.map(async machine => ({ machine, records: (await api.get<Page<MaintenanceRecord>>(`/machines/${machine.id}/maintenance-records`, { params: { page: 0, size: 20, sort: "performedAt,desc" } })).data }))),
      ]);
      return { machines: machines.data, incidents: incidents.data, orders: orders.data, inventory: inventory.data, sensorReadings, maintenance };
    },
    staleTime: 60_000,
  });
}
