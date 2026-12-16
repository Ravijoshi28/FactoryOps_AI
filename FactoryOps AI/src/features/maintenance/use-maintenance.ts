"use client";
import { useMutation,useQuery,useQueryClient } from "@tanstack/react-query";
import { createMaintenance,getMachineMaintenance,type MaintenanceCreateRequest } from "@/lib/api/maintenance.api";
export function useMachineMaintenance(machineId:number,page=0){return useQuery({queryKey:["machine-maintenance",machineId,page],queryFn:()=>getMachineMaintenance(machineId,page),enabled:machineId>0,staleTime:30_000});}
export function useCreateMaintenance(){const client=useQueryClient();return useMutation({mutationFn:(request:MaintenanceCreateRequest)=>createMaintenance(request),onSuccess:async record=>{await client.invalidateQueries({queryKey:["machine-maintenance",record.machineId]});await client.invalidateQueries({queryKey:["incident-maintenance",record.machineId]});await client.invalidateQueries({queryKey:["overview-summary"]});}});}
