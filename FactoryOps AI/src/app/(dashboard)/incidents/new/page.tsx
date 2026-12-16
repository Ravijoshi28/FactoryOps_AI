import { IncidentReportPage } from "@/features/incidents/incident-report-page";
import { Suspense } from "react";
export default function NewIncidentRoute(){return <Suspense fallback={<div className="h-96 animate-pulse rounded-lg bg-white"/>}><IncidentReportPage/></Suspense>;}
