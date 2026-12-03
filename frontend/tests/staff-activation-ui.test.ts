import { createElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@/lib/api";
import { meetsPasswordPolicy } from "@/lib/password-validation";
import ActivateStaffPage, {
    activateStaffAccount,
    beginStaffActivationSubmission,
    endStaffActivationSubmission,
    staffActivationErrorMessage,
    validateStaffActivationValues,
} from "@/app/(auth)/activate-staff/page";

const VALID_VALUES = {
    email: "doctor@example.invalid",
    activationCode: "synthetic-activation-code",
    password: "Synthetic1!",
    confirmPassword: "Synthetic1!",
};

beforeEach(() => {
    vi.stubGlobal("fetch", vi.fn<typeof fetch>());
});

afterEach(() => {
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
});

function csrfResponse(): Response {
    return new Response(JSON.stringify({ csrfToken: "A".repeat(43) }), {
        status: 200,
        headers: { "content-type": "application/json" },
    });
}

describe("staff activation validation", () => {
    it("requires every field and validates the email", () => {
        expect(validateStaffActivationValues({
            email: "",
            activationCode: "",
            password: "",
            confirmPassword: "",
        })).toMatchObject({
            email: "Email address is required.",
            activationCode: "Activation code is required.",
            password: "Password is required.",
            confirmPassword: "Confirm your password.",
        });

        expect(validateStaffActivationValues({
            ...VALID_VALUES,
            email: "not-an-email",
        }).email).toBe("Enter a valid email address.");
    });

    it("requires matching passwords that meet the existing password policy", () => {
        expect(validateStaffActivationValues({
            ...VALID_VALUES,
            confirmPassword: "Different1!",
        }).confirmPassword).toBe("Passwords do not match.");
        expect(meetsPasswordPolicy("short1!")).toBe(false);
        expect(meetsPasswordPolicy("Synthetic1!")).toBe(true);
    });

    it("renders accessible fields and a login link", () => {
        const markup = renderToStaticMarkup(createElement(ActivateStaffPage));

        expect(markup).toContain('name="email"');
        expect(markup).toContain('name="activationCode"');
        expect(markup).toContain('name="password"');
        expect(markup).toContain('name="confirmPassword"');
        expect(markup).toContain('href="/login"');
        expect(markup).toContain("Activate Account");
    });

    it("prevents a second submission until the active request finishes", () => {
        const lock = { current: false };

        expect(beginStaffActivationSubmission(lock)).toBe(true);
        expect(beginStaffActivationSubmission(lock)).toBe(false);
        endStaffActivationSubmission(lock);
        expect(beginStaffActivationSubmission(lock)).toBe(true);
    });
});

describe("staff activation API behavior", () => {
    it("posts exactly the required payload and accepts HTTP 204 without parsing a body", async () => {
        const successResponse = new Response(null, { status: 204 });
        const jsonSpy = vi.spyOn(successResponse, "json");
        const textSpy = vi.spyOn(successResponse, "text");
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(csrfResponse())
            .mockResolvedValueOnce(successResponse);
        vi.stubGlobal("fetch", fetchMock);

        await expect(activateStaffAccount({
            email: VALID_VALUES.email,
            activationCode: VALID_VALUES.activationCode,
            password: VALID_VALUES.password,
        })).resolves.toBeUndefined();

        expect(fetchMock).toHaveBeenCalledTimes(2);
        const [endpoint, options] = fetchMock.mock.calls[1];
        expect(String(endpoint)).toBe("/api/v1/auth/activate-staff");
        expect(options?.method).toBe("POST");
        expect(options?.body).toBe(JSON.stringify({
            email: VALID_VALUES.email,
            activationCode: VALID_VALUES.activationCode,
            password: VALID_VALUES.password,
        }));
        expect(Object.keys(JSON.parse(String(options?.body))).sort()).toEqual([
            "activationCode",
            "email",
            "password",
        ]);
        expect(new Headers(options?.headers).get("x-csrf-token")).toBe("A".repeat(43));
        expect(options?.credentials).toBe("same-origin");
        expect(jsonSpy).not.toHaveBeenCalled();
        expect(textSpy).not.toHaveBeenCalled();
    });

    it("surfaces the BFF validation error safely", async () => {
        const fetchMock = vi.fn<typeof fetch>()
            .mockResolvedValueOnce(csrfResponse())
            .mockResolvedValueOnce(new Response(
                JSON.stringify({ error: "Invalid request" }),
                {
                    status: 400,
                    headers: { "content-type": "application/json" },
                },
            ));
        vi.stubGlobal("fetch", fetchMock);

        await expect(activateStaffAccount({
            email: VALID_VALUES.email,
            activationCode: VALID_VALUES.activationCode,
            password: VALID_VALUES.password,
        })).rejects.toMatchObject({
            status: 400,
            message: "Invalid request",
        });
    });

    it("does not display unexpected network details", () => {
        expect(staffActivationErrorMessage(
            new TypeError("private host detail"),
        )).toBe("A network error occurred. Check the connection and try again.");
        expect(staffActivationErrorMessage(
            new ApiError(400, "Invalid request"),
        )).toBe("Invalid request");
    });
});
