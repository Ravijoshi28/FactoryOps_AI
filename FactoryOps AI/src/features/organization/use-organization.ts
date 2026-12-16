"use client";
import { useMutation,useQuery,useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { createEmployee,getEmployees,getMyOrganization,updateMyOrganization,type EmployeeCreateRequest,type OrganizationUpdateRequest } from "@/lib/api/organization.api";
export function useOrganization(){return useQuery({queryKey:["organization-me"],queryFn:getMyOrganization,staleTime:5*60_000});}
export function useEmployees(){return useQuery({queryKey:["organization-employees"],queryFn:getEmployees,staleTime:60_000});}
export function useOrganizationMutations(){const client=useQueryClient();return {update:useMutation({mutationFn:(request:OrganizationUpdateRequest)=>updateMyOrganization(request),onSuccess:async organization=>{client.setQueryData(["organization-me"],organization);await client.invalidateQueries({queryKey:["organization-me"]});toast.success("Organization details saved.");}}),createEmployee:useMutation({mutationFn:(request:EmployeeCreateRequest)=>createEmployee(request),onSuccess:async()=>{await client.invalidateQueries({queryKey:["organization-employees"]});await client.invalidateQueries({queryKey:["technicians"]});toast.success("Employee account added.");}})};}

