import type { ReactNode } from "react";

interface StatCardProps {
  label: string;
  value: ReactNode;
  hint?: ReactNode;
  tone?: "neutral" | "success" | "danger" | "warning" | "info";
}

const toneClasses: Record<NonNullable<StatCardProps["tone"]>, string> = {
  neutral: "text-white",
  success: "text-success",
  danger:  "text-danger",
  warning: "text-warning",
  info:    "text-accent",
};

export default function StatCard({ label, value, hint, tone = "neutral" }: StatCardProps) {
  return (
    <div className="card">
      <div className="text-xs uppercase tracking-wider text-dim">{label}</div>
      <div className={`text-2xl font-bold mt-2 tabular-nums ${toneClasses[tone]}`}>
        {value}
      </div>
      {hint && <div className="text-xs text-dim mt-1">{hint}</div>}
    </div>
  );
}
