import { api } from "@/lib/api/axios";
import type { OrganizationRole } from "@/types/organization";

export type Organization = { id:number; name:string; industry:string|null; address:string|null; createdAt:string; updatedAt:string };
export type OrganizationRegistrationRequest = { organizationName:string; industry:string|null; address:string|null; ownerName:string; ownerEmail:string; ownerPassword:string };
export type OrganizationUpdateRequest = { name:string; industry:string|null; address:string|null };
export type Employee = { id:number; name:string; email:string; role:OrganizationRole; enabled:boolean };
export type EmployeeCreateRequest = { name:string; email:string; password:string; role:Exclude<OrganizationRole,"OWNER"> };
export async function registerOrganization(request:OrganizationRegistrationRequest){return (await api.post<Organization>("/organizations/register",request)).data;}
export async function getMyOrganization(){return (await api.get<Organization>("/organizations/me")).data;}
export async function updateMyOrganization(request:OrganizationUpdateRequest){return (await api.patch<Organization>("/organizations/me",request)).data;}
export async function getEmployees(){return (await api.get<Employee[]>("/organizations/me/employees")).data;}
export async function createEmployee(request:EmployeeCreateRequest){return (await api.post<Employee>("/organizations/me/employees",request)).data;}
