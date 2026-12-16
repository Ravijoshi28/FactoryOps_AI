import type { ReactNode } from "react";
import { Providers } from "@/components/providers";
import { Toaster } from "sonner";
import "./globals.css";

export const metadata = {
  title: "FactoryOps AI | Operations",
  description: "Industrial maintenance and factory operations management.",
};

export default function RootLayout({ children }: Readonly<{ children: ReactNode }>) {
  return <html lang="en"><body><Providers>{children}<Toaster position="top-right" richColors/></Providers></body></html>;
}
