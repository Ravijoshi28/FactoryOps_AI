import type { Page } from "@/types/machines";
import type { Machine } from "@/types/machines";
import type { SensorReading } from "@/types/monitoring";
import type { MaintenanceRecord } from "@/types/maintenance";
import type { Incident, InventoryItem, WorkOrder } from "@/lib/api/dashboard.api";

export type OverviewData = {
  machines: Page<Machine>;
  incidents: Page<Incident>;
  orders: Page<WorkOrder>;
  inventory: Page<InventoryItem>;
  sensorReadings: Array<{ machine: Machine; readings: Page<SensorReading> }>;
  maintenance: Array<{ machine: Machine; records: Page<MaintenanceRecord> }>;
};
