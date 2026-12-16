"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { createIncident, getIncident, getIncidentDiagnosis, getIncidents, updateIncidentStatus, type IncidentCreateRequest, type IncidentListParams } from "@/lib/api/incidents.api";
import type { DiagnosisProcessingStatus, IncidentStatus } from "@/types/incidents";

export function useIncidents(params: IncidentListParams) {
  return useQuery({ queryKey: ["incidents", params], queryFn: () => getIncidents(params), staleTime: 30_000 });
}
export function useIncident(id: number) {
  return useQuery({ queryKey: ["incident", id], queryFn: () => getIncident(id), enabled: Number.isFinite(id) && id > 0,
    refetchInterval: query => ["PENDING", "PROCESSING"].includes(query.state.data?.incident.diagnosisStatus ?? "") ? 5000 : false });
}
export function useIncidentDiagnosis(id: number, status: DiagnosisProcessingStatus) {
  return useQuery({ queryKey: ["incident-diagnosis", id], queryFn: () => getIncidentDiagnosis(id),
    enabled: Number.isFinite(id) && id > 0,
    refetchInterval: query => ["PENDING", "PROCESSING"].includes(status)
      || (["COMPLETED", "REQUIRES_REVIEW"].includes(status) && query.state.data == null) ? 5000 : false });
}
export function useUpdateIncidentStatus(id: number) {
  const client = useQueryClient();
  return useMutation({ mutationFn: (status: IncidentStatus) => updateIncidentStatus(id, status), onSuccess: async incident => {
    await Promise.all([
      client.invalidateQueries({ queryKey: ["incident", id] }),
      client.invalidateQueries({ queryKey: ["incidents"] }),
      client.invalidateQueries({ queryKey: ["machine-incidents", incident.machineId] }),
      client.invalidateQueries({ queryKey: ["overview-summary"] }),
    ]);
  } });
}
export function useCreateIncident() {
  const client=useQueryClient();
  return useMutation({mutationFn:(request:IncidentCreateRequest)=>createIncident(request),onSuccess:async incident=>{
    await Promise.all([
      client.invalidateQueries({queryKey:["incidents"]}),
      client.invalidateQueries({queryKey:["machine-incidents",incident.machineId]}),
      client.invalidateQueries({queryKey:["overview-summary"]}),
    ]);
  }});
}
