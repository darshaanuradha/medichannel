import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it } from "vitest";

import PublicHeader from "@/components/public/PublicHeader";
import PublicLandingExperience from "@/components/public/PublicLandingExperience";

describe("public booking landing experience", () => {
    it("renders the editorial booking journey with live roster and without decorative hero artwork", () => {
        const markup = renderToStaticMarkup(createElement(PublicLandingExperience));

        expect(markup).toContain("Book the Right Doctor");
        expect(markup).toContain("Without the Wait.");
        expect(markup).toContain(
            "Check instantly if your preferred specialist is available, compare in-clinic and online sessions with live remaining slots, and track your queue token in real time.",
        );
        expect(markup).toContain('aria-label="Doctor availability search"');
        expect(markup).toContain("Next Open Sessions");
        expect(markup).toContain("Find Your Doctor &amp; Compare Sessions");
        expect(markup).toContain("Hospital &amp; Clinic Notices");
        expect(markup).not.toContain("hero-3d-figure");
        expect(markup).not.toContain("hero-3d-scene");
        expect(markup).not.toContain("hero-ambient-bg");
        expect(markup).not.toContain("hero-showcase-stack");
    });

    it("renders the responsive public header with accessible mobile menu controls", () => {
        const markup = renderToStaticMarkup(createElement(PublicHeader));

        expect(markup).toContain("MediChannel");
        expect(markup).toContain("Lanka Care Hospital");
        expect(markup).toContain('aria-label="Primary navigation"');
        expect(markup).toContain('aria-label="Open menu"');
        expect(markup).toContain('aria-expanded="false"');
        expect(markup).toContain('aria-controls="public-mobile-nav"');
        expect(markup).toContain("Sign In");
        expect(markup).toContain("Create Account");
    });
});
