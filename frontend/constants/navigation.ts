import type { FrontendRole } from "@/lib/auth-contract";

export type UserRole = FrontendRole;

export interface NavigationItem {
    label: string;
    href: string;
    icon: string;
}

export const navigationConfig: Record<UserRole, NavigationItem[]> = {
    patient: [
        {
            label: "Dashboard",
            href: "/patient/dashboard",
            icon: "⌂",
        },
        {
            label: "My Appointments",
            href: "/patient/appointments",
            icon: "▣",
        },
        {
            label: "Notifications",
            href: "/patient/notifications",
            icon: "🔔",
        },
        {
            label: "My Profile",
            href: "/patient/profile",
            icon: "◉",
        },
    ],

    doctor: [
        {
            label: "Dashboard",
            href: "/doctor/dashboard",
            icon: "⌂",
        },
        {
            label: "Appointments",
            href: "/doctor/appointments",
            icon: "▣",
        },
        {
            label: "My Patients",
            href: "/doctor/patients",
            icon: "♙",
        },
    ],

    staff: [
        {
            label: "Dashboard",
            href: "/staff/dashboard",
            icon: "⌂",
        },
        {
            label: "Rooms",
            href: "/staff/rooms",
            icon: "◫",
        },
        {
            label: "Doctors",
            href: "/staff/doctors",
            icon: "⚕",
        },
        {
            label: "Sessions",
            href: "/staff/sessions",
            icon: "◷",
        },
        {
            label: "Reception",
            href: "/staff/appointments",
            icon: "▣",
        },
        {
            label: "Reports",
            href: "/staff/reports",
            icon: "▤",
        },
        {
            label: "Notices",
            href: "/staff/notices",
            icon: "◪",
        },
        {
            label: "Feedback",
            href: "/staff/feedback",
            icon: "★",
        },
    ],

    admin: [
        {
            label: "Dashboard",
            href: "/admin/dashboard",
            icon: "⌂",
        },
        {
            label: "Users",
            href: "/admin/users",
            icon: "♙",
        },
        {
            label: "Doctors",
            href: "/admin/doctors",
            icon: "⚕",
        },
        {
            label: "Reports",
            href: "/admin/reports",
            icon: "▤",
        },
    ],
};