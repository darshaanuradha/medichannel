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
            icon: "01",
        },
        {
            label: "My Appointments",
            href: "/patient/appointments",
            icon: "02",
        },
        {
            label: "Notifications",
            href: "/patient/notifications",
            icon: "03",
        },
        {
            label: "My Profile",
            href: "/patient/profile",
            icon: "04",
        },
    ],

    doctor: [
        {
            label: "Dashboard",
            href: "/doctor/dashboard",
            icon: "01",
        },
        {
            label: "Appointments",
            href: "/doctor/appointments",
            icon: "02",
        },
    ],

    staff: [
        {
            label: "Dashboard",
            href: "/staff/dashboard",
            icon: "01",
        },
        {
            label: "Specialisations",
            href: "/staff/specialisations",
            icon: "02",
        },
        {
            label: "Rooms",
            href: "/staff/rooms",
            icon: "03",
        },
        {
            label: "Doctors",
            href: "/staff/doctors",
            icon: "04",
        },
        {
            label: "Sessions",
            href: "/staff/sessions",
            icon: "05",
        },
        {
            label: "Reception",
            href: "/staff/appointments",
            icon: "06",
        },
        {
            label: "Reports",
            href: "/staff/reports",
            icon: "07",
        },
        {
            label: "Notices",
            href: "/staff/notices",
            icon: "08",
        },
        {
            label: "Feedback",
            href: "/staff/feedback",
            icon: "09",
        },
    ],

    admin: [
        {
            label: "Dashboard",
            href: "/admin/dashboard",
            icon: "01",
        },
        {
            label: "Users",
            href: "/admin/users",
            icon: "02",
        },
        {
            label: "Audit Log",
            href: "/admin/reports",
            icon: "03",
        },
    ],
};