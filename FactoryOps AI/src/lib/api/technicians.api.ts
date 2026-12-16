import { api } from "@/lib/api/axios";
import type { Page } from "@/types/machines";
import type { OrganizationRole } from "@/types/organization";

export type TechnicianAvailability = "AVAILABLE" | "BUSY" | "ON_LEAVE" | "OFFLINE";
export type Technician = { id:number; userId:number; name:string; email:string; skills:string[]; availability:TechnicianAvailability };
export type Employee = { id:number; name:string; email:string; role:OrganizationRole; enabled:boolean };
export type TechnicianCreateRequest = { employeeUserId:number; skills:string[]; availability:TechnicianAvailability|null };
export type TechnicianUpdateRequest = { skills:string[]; availability:TechnicianAvailability };
export async function getTechnicians(params:{page?:number;size?:number;availability?:TechnicianAvailability;skill?:string}={}) { return (await api.get<Page<Technician>>("/technicians",{params})).data; }
export async function getTechnician(id:number) { return (await api.get<Technician>(`/technicians/${id}`)).data; }
export async function createTechnician(request:TechnicianCreateRequest) { return (await api.post<Technician>("/technicians",request)).data; }
export async function updateTechnician(id:number,request:TechnicianUpdateRequest) { return (await api.put<Technician>(`/technicians/${id}`,request)).data; }
export async function updateTechnicianAvailability(id:number,availability:TechnicianAvailability) { return (await api.patch<Technician>(`/technicians/${id}/availability`,{availability})).data; }
export async function getOrganizationEmployees() { return (await api.get<Employee[]>("/organizations/me/employees")).data; }
