import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => ({
    useRouter: () => ({
        replace: vi.fn(),
        refresh: vi.fn(),
    }),
}));

import LoginPage from "@/app/(auth)/login/page";

describe("login page navigation", () => {
    it("links staff with an activation code to the activation page", () => {
        const markup = renderToStaticMarkup(createElement(LoginPage));

        expect(markup).toContain('<a href="/register">Create Account</a>');
        expect(markup).toContain("Staff member with an activation code?");
        expect(markup).toContain(
            '<a href="/activate-staff">Activate Staff Account</a>',
        );
    });
});
