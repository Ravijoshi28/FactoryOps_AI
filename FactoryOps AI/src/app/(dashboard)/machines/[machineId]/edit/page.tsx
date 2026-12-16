"use client";
import { useParams } from "next/navigation";
import { MachineForm } from "@/features/machines/machine-form";
import { useMachine } from "@/features/machines/use-machines";
export default function EditMachinePage() {
  const params = useParams<{ machineId: string }>();
  const { data, isLoading, isError } = useMachine(Number(params.machineId));
  if (isLoading) return <div className="h-64 animate-pulse rounded-lg bg-white"/>;
  if (isError || !data) return <div className="rounded border border-rose-200 bg-rose-50 p-6 text-sm text-rose-700">Could not load machine details.</div>;
  return <MachineForm machine={data}/>;
}
