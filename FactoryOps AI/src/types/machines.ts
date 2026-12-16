export type Page<T> = {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
};

export type MachineStatus = "OPERATIONAL" | "WARNING" | "CRITICAL" | "UNDER_MAINTENANCE" | "OFFLINE";
export type MachineOperatingLimit = {
  parameterKey: string;
  minimumValue: number | null;
  maximumValue: number | null;
  unit: string | null;
};
export type Machine = {
  id: number;
  name: string;
  machineCode: string;
  machineType: string;
  manufacturer: string | null;
  modelNumber: string | null;
  installationDate: string | null;
  status: MachineStatus;
  operatingLimits: MachineOperatingLimit[];
  createdAt: string;
  updatedAt: string;
};
export type MachineRequest = Omit<Machine, "id" | "operatingLimits" | "createdAt" | "updatedAt">;
export type MachineCreateRequest = MachineRequest;
export type MachineUpdateRequest = MachineRequest;
