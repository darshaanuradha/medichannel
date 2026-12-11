import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";

vi.mock("@/lib/api", () => ({
    apiGet: vi.fn(),
    apiPost: vi.fn(),
}));

import AccountManager from "@/app/(admin)/admin/users/AccountManager";

describe("AccountManager styling contract", () => {
    it("uses global semantic classes instead of an unresolved CSS-module object", () => {
        const markup = renderToStaticMarkup(createElement(AccountManager));

        expect(markup).toContain('class="staff-create-form account-create-form"');
        expect(markup).toContain('class="staff-create-field"');
        expect(markup).toContain('class="account-filters"');
        expect(markup).not.toContain("undefined");
    });
});
