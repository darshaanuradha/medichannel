import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => ({
    useRouter: () => ({
        replace: vi.fn(),
        refresh: vi.fn(),
    }),
}));

import Header from "@/components/navigation/Header";

describe("top bar notification icon", () => {
    it("renders a decorative bell while preserving the notification label and dot", () => {
        const markup = renderToStaticMarkup(createElement(Header, {
            title: "Dashboard",
            onMenuClick: () => undefined,
            user: { userId: "1", role: "ADMIN" },
        }));
        const notificationButton = markup.match(
            /<button class="notification-button"[\s\S]*?<\/button>/,
        )?.[0];

        expect(notificationButton).toBeDefined();
        expect(notificationButton).toContain('aria-label="Notifications"');
        expect(notificationButton).toContain('<svg aria-hidden="true"');
        expect(notificationButton).toContain('class="notification-dot"');
        expect(notificationButton).not.toContain("♧");
    });
});
