import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => ({
    usePathname: () => "/patient/dashboard",
    useRouter: () => ({
        replace: vi.fn(),
        refresh: vi.fn(),
    }),
}));

import Header from "@/components/navigation/Header";
import Sidebar from "@/components/navigation/Sidebar";

describe("top bar notification icon", () => {
    it("renders the interactive NotificationBell with userId while preserving the notification label and dot", () => {
        const markup = renderToStaticMarkup(createElement(Header, {
            title: "Dashboard",
            onMenuClick: () => undefined,
            user: { userId: "1", role: "ADMIN" },
        }));
        const notificationButton = markup.match(
            /<button[^>]*class="[^"]*\bnotification-button\b[^"]*"[\s\S]*?<\/button>/,
        )?.[0];

        expect(markup).toContain('data-user-id="1"');
        expect(notificationButton).toBeDefined();
        expect(notificationButton).toContain('aria-label="Notifications"');
        expect(notificationButton).toContain('aria-haspopup="dialog"');
        expect(notificationButton).toContain('<svg aria-hidden="true"');
        expect(notificationButton).toContain("notification-dot");
        expect(notificationButton).not.toContain("♧");
    });

    it("shows account name and role with a profile link in top bar and sidebar when displayName is present", () => {
        const user = { userId: "5", role: "CUSTOMER" as const, displayName: "Anuradha Perera" };

        const headerMarkup = renderToStaticMarkup(createElement(Header, {
            title: "Patient Portal",
            onMenuClick: () => undefined,
            user,
        }));
        expect(headerMarkup).toContain('href="/patient/profile"');
        expect(headerMarkup).toContain("<strong>Anuradha Perera</strong>");
        expect(headerMarkup).toContain("<span>CUSTOMER</span>");
        expect(headerMarkup).toContain(">AP<");
        expect(headerMarkup).not.toContain("Account 5");

        const sidebarMarkup = renderToStaticMarkup(createElement(Sidebar, {
            role: "patient",
            user,
            mobileOpen: false,
            onClose: () => undefined,
        }));
        expect(sidebarMarkup).toContain('href="/patient/profile"');
        expect(sidebarMarkup).toContain("<strong>Anuradha Perera</strong>");
        expect(sidebarMarkup).toContain("<span>CUSTOMER</span>");
        expect(sidebarMarkup).not.toContain("Account #5");
    });

    it("shows role only with a profile link when displayName is missing", () => {
        const user = { userId: "5", role: "ADMIN" as const };

        const headerMarkup = renderToStaticMarkup(createElement(Header, {
            title: "Administration",
            onMenuClick: () => undefined,
            user,
        }));
        expect(headerMarkup).toContain('href="/admin/profile"');
        expect(headerMarkup).toContain("<strong>ADMIN</strong>");
        expect(headerMarkup).not.toContain("Account 5");
        expect(headerMarkup).not.toContain("<span>ADMIN</span>");

        const sidebarMarkup = renderToStaticMarkup(createElement(Sidebar, {
            role: "admin",
            user,
            mobileOpen: false,
            onClose: () => undefined,
        }));
        expect(sidebarMarkup).toContain('href="/admin/profile"');
        expect(sidebarMarkup).toContain("<strong>ADMIN</strong>");
        expect(sidebarMarkup).not.toContain("Account #5");
    });

    it("renders the portal badge, workspace kicker, and active section pill for portal titles", () => {
        const patientMarkup = renderToStaticMarkup(createElement(Header, {
            title: "Patient Portal",
            role: "patient",
            onMenuClick: () => undefined,
            user: { userId: "5", role: "CUSTOMER", displayName: "Anuradha Perera" },
        }));
        expect(patientMarkup).toContain("topbar-badge-patient");
        expect(patientMarkup).toContain("MediChannel · Patient Care");
        expect(patientMarkup).toContain("<h1>Patient Portal</h1>");
        expect(patientMarkup).toContain("topbar-section-pill");
        expect(patientMarkup).toContain(">Dashboard<");

        const adminMarkup = renderToStaticMarkup(createElement(Header, {
            title: "Administration Portal",
            role: "admin",
            onMenuClick: () => undefined,
            user: { userId: "1", role: "ADMIN" },
        }));
        expect(adminMarkup).toContain("topbar-badge-admin");
        expect(adminMarkup).toContain("MediChannel · System Governance");
        expect(adminMarkup).toContain("<h1>Administration Portal</h1>");
        expect(adminMarkup).not.toContain("topbar-section-pill");
    });
});
