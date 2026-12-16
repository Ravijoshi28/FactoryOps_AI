import { api } from "@/lib/api/axios";
import type { Page } from "@/types/machines";
import type { IncidentStatus, IncidentSeverity, DiagnosisProcessingStatus } from "@/types/incidents";

export type Incident = {
  id: number;
  machineId: number;
  machineName: string;
  machineCode: string;
  title: string;
  description: string;
  symptoms: string | null;
  reportedByName: string | null;
  manualReport: boolean;
  observedTemperature: number | null;
  observedVibration: number | null;
  observedOperatingHours: number | null;
  observedNoiseLevel: number | null;
  severity: IncidentSeverity;
  status: IncidentStatus;
  diagnosisStatus: DiagnosisProcessingStatus;
  detectedAt: string;
  resolvedAt: string | null;
  createdAt: string;
  updatedAt: string;
};
export type IncidentHistoryEntry = { fromStatus: IncidentStatus | null; toStatus: IncidentStatus; actorUserId: number; changedAt: string };
export type IncidentDetail = { incident: Incident; statusHistory: IncidentHistoryEntry[] };
export type DiagnosisSource = { evidenceId: string; sourceType: string; title: string; source: string; documentId: string | null; pageStart: number | null; pageEnd: number | null };
export type DiagnosisResult = {
  incidentId: number; idempotencyKey: string; status: "REQUIRES_INSPECTION" | "INSUFFICIENT_EVIDENCE";
  severity: IncidentSeverity; summary: string;
  possibleCauses: Array<{ cause: string; confidence: number; explanation: string; supportingEvidence: string[]; contradictingOrMissingEvidence: string[]; sources: DiagnosisSource[] }>;
  supportingEvidence: string[]; recommendedChecks: string[]; recommendedActions: string[];
  references: DiagnosisSource[]; missingInformation: string[]; requiresHumanApproval: true;
};
export type DiagnosisRecord = { id: number; version: number; status: string; createdAt: string; diagnosis: DiagnosisResult };
export type IncidentListParams = { page?: number; size?: number; sort?: string; status?: IncidentStatus; severity?: IncidentSeverity; machineId?: number };
export type IncidentCreateRequest = {
  machineId:number; title:string; description:string; symptoms:string; severity:IncidentSeverity;
  observedTemperature?:number|null; observedVibration?:number|null; observedOperatingHours?:number|null;
  observedNoiseLevel?:number|null; occurredAt?:string|null;
};

export async function getIncidents(params: IncidentListParams = {}) {
  const { data } = await api.get<Page<Incident>>("/incidents", { params });
  return data;
}
export async function getIncident(id: number) {
  const { data } = await api.get<IncidentDetail>(`/incidents/${id}`);
  return data;
}
export async function createIncident(request:IncidentCreateRequest) {
  const {data}=await api.post<Incident>("/incidents",request);
  return data;
}
export async function getIncidentDiagnosis(id: number): Promise<DiagnosisRecord | null> {
  const response = await api.get<DiagnosisRecord>(`/incidents/${id}/diagnosis`, { validateStatus: status => status === 200 || status === 204 });
  return response.status === 204 ? null : response.data;
}
export async function updateIncidentStatus(id: number, status: IncidentStatus) {
  const { data } = await api.patch<Incident>(`/incidents/${id}/status`, { status });
  return data;
}
