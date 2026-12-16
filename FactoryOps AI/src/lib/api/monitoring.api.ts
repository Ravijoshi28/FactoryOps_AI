import { api } from "@/lib/api/axios";
import type { Page } from "@/types/machines";
import type { SensorReading } from "@/types/monitoring";
import type { IncidentResponse } from "@/types/incidents";

export async function getSensorReadings(machineId: number, params: { page?: number; size?: number } = { page: 0, size: 100 }) {
  const { data } = await api.get<Page<SensorReading>>(`/machines/${machineId}/sensor-readings`, { params });
  return data;
}

export async function getMachineMonitoringIncidents(machineId: number) {
  const { data } = await api.get<Page<IncidentResponse>>(`/machines/${machineId}/sensor-readings/incidents`, { params: { page: 0, size: 20, sort: "detectedAt,desc" } });
  return data;
}
