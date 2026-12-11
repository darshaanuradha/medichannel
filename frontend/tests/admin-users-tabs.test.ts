import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";

vi.mock("@/components/admin/AdminStaffManagement", () => ({
    default: () => createElement("div", null, "Staff onboarding"),
}));

vi.mock("@/app/(admin)/admin/users/AccountManager", () => ({
    default: () => createElement("div", null, "Account management"),
}));

import AdminUsersTabs from "@/app/(admin)/admin/users/AdminUsersTabs";

describe("AdminUsersTabs", () => {
    it("renders one consistent tab group for account and activation workflows", () => {
        const markup = renderToStaticMarkup(createElement(AdminUsersTabs));

        expect(markup).toContain('role="tablist"');
        expect(markup).toContain('class="admin-users-tabs"');
        expect(markup).toContain('class="admin-users-tab admin-users-tab-active"');
        expect(markup).toContain("All Accounts &amp; Password Resets");
        expect(markup).toContain("Staff Onboarding &amp; Activation Codes");
    });
});
