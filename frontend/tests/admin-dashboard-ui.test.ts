import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";

import AdminDashboardPage from "@/app/(admin)/admin/dashboard/page";

describe("Administration Dashboard UI", () => {
    it("renders the wide executive hero, 5 bento account cards, 24h system activity, recent activity feed, and governance shortcuts", () => {
        const markup = renderToStaticMarkup(createElement(AdminDashboardPage));

        expect(markup).toContain("adm-dashboard");
        expect(markup).toContain("adm-hero");
        expect(markup).toContain("Administration Dashboard");
        expect(markup).toContain("Operational");

        // All 5 account directory cards
        expect(markup).toContain("Total Accounts");
        expect(markup).toContain("Doctors");
        expect(markup).toContain("Managers");
        expect(markup).toContain("Patients");
        expect(markup).toContain("Inactive");

        // System activity + recent feed + governance panels
        expect(markup).toContain("System Activity");
        expect(markup).toContain("Recent Activity");
        expect(markup).toContain("Account Distribution");
        expect(markup).toContain("Account Access Health");
        expect(markup).toContain("Account Administration");

        // Navigation links
        expect(markup).toContain('href="/admin/users"');
        expect(markup).toContain('href="/admin/reports"');
    });
});
