import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";

import PublicLandingExperience from "@/components/public/PublicLandingExperience";

describe("public booking landing experience", () => {
    it("renders the primary booking journey without decorative hero artwork", () => {
        const markup = renderToStaticMarkup(createElement(PublicLandingExperience));

        expect(markup).toContain("Book the Right Doctor");
        expect(markup).toContain("Without the Wait.");
        expect(markup).toContain('aria-label="Quick doctor availability checker"');
        expect(markup).toContain("THE BOOKING ROUTE");
        expect(markup).toContain('class="hero-3d-figure"');
        expect(markup).toContain('class="hero-3d-figure-cross"');
        expect(markup).not.toContain("hero-ambient-bg");
        expect(markup).not.toContain("hero-showcase-stack");
    });
});
