import type { IconName } from "@/components/common/AppIcon";
import type { FrontendRole } from "@/lib/auth-contract";

export type UserRole = FrontendRole;

export interface NavigationItem {
    label: string;
    href: string;
    icon: IconName;
}

export const navigationConfig: Record<UserRole, NavigationItem[]> = {
    patient: [
        {
            label: "Dashboard",
            href: "/patient/dashboard",
            icon: "dashboard",
        },
        {
            label: "My Appointments",
            href: "/patient/appointments",
            icon: "appointments",
        },
        {
            label: "Notifications",
            href: "/patient/notifications",
            icon: "bell",
        },
        {
            label: "My Profile",
            href: "/patient/profile",
            icon: "profile",
        },
    ],

    doctor: [
        {
            label: "Dashboard",
            href: "/doctor/dashboard",
            icon: "dashboard",
        },
        {
            label: "Appointments",
            href: "/doctor/appointments",
            icon: "stethoscope",
        },
    ],

    staff: [
        {
            label: "Dashboard",
            href: "/staff/dashboard",
            icon: "dashboard",
        },
        {
            label: "Specialisations",
            href: "/staff/specialisations",
            icon: "stethoscope",
        },
        {
            label: "Rooms",
            href: "/staff/rooms",
            icon: "rooms",
        },
        {
            label: "Doctors",
            href: "/staff/doctors",
            icon: "doctors",
        },
        {
            label: "Sessions",
            href: "/staff/sessions",
            icon: "calendar-clock",
        },
        {
            label: "Reception",
            href: "/staff/appointments",
            icon: "reception",
        },
        {
            label: "Reports",
            href: "/staff/reports",
            icon: "reports",
        },
        {
            label: "Notices",
            href: "/staff/notices",
            icon: "notices",
        },
        {
            label: "Feedback",
            href: "/staff/feedback",
            icon: "feedback",
        },
    ],

    admin: [
        {
            label: "Dashboard",
            href: "/admin/dashboard",
            icon: "dashboard",
        },
        {
            label: "Users",
            href: "/admin/users",
            icon: "users",
        },
        {
            label: "Audit Log",
            href: "/admin/reports",
            icon: "shield-check",
        },
    ],
};