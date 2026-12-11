import type { ReactNode } from "react";
import AppIcon, { isIconName, type IconName } from "@/components/common/AppIcon";

interface StatCardProps {
    title: string;
    value: string | number;
    description: string;
    icon: IconName | ReactNode;
}

export default function StatCard({
    title,
    value,
    description,
    icon,
}: StatCardProps) {
    return (
        <div className="stat-card">

            <div className="stat-card-top">
                <span>{title}</span>
                <div className="stat-icon" aria-hidden="true">
                    {isIconName(icon) ? <AppIcon name={icon} size={18} /> : icon}
                </div>
            </div>

            <h3>{value}</h3>

            <p>{description}</p>

        </div>
    );
}