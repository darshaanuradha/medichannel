const API_URL = "/api/v1";

export class ApiRequestError extends Error {
    readonly status: number;
    readonly fieldErrors?: Record<string, string>;

    constructor(
        message: string,
        status: number,
        fieldErrors?: Record<string, string>,
    ) {
        super(message);
        this.name = "ApiRequestError";
        this.status = status;
        this.fieldErrors = fieldErrors;
    }
}

async function apiRequest<T>(
    endpoint: string,
    options: RequestInit = {}
): Promise<T> {
    const method = options.method?.toUpperCase() ?? "GET";
    const headers = new Headers(options.headers);
    if (method !== "GET" && method !== "HEAD") {
        const csrf = await fetch("/api/v1/auth/csrf", {
            cache: "no-store",
            credentials: "same-origin",
        });
        const csrfBody: unknown = await csrf.json().catch(() => null);
        if (!csrf.ok || !isCsrfResponse(csrfBody)) {
            throw new ApiRequestError(
                "Unable to start a secure request. Please try again.",
                csrf.status || 500,
            );
        }
        headers.set("X-CSRF-Token", csrfBody.csrfToken);
    }

    const response = await fetch(`${API_URL}${endpoint}`, {
        ...options,
        headers: {
            "Content-Type": "application/json",
            ...Object.fromEntries(headers.entries()),
        },
        credentials: "same-origin",
        cache: "no-store",
    });

    if (!response.ok) {
        let message = `API Error: ${response.status}`;
        let fieldErrors: Record<string, string> | undefined;

        try {
            const errorData: unknown = await response.json();
            if (errorData && typeof errorData === "object") {
                if ("error" in errorData && typeof errorData.error === "string" && errorData.error) {
                    message = errorData.error;
                }
                fieldErrors = extractFieldErrors(errorData);
            }
        } catch {
            // Keep the default error message.
        }

        throw new ApiRequestError(message, response.status, fieldErrors);
    }

    if (response.status === 204) {
        return undefined as T;
    }

    return response.json();
}

export function apiGet<T>(endpoint: string): Promise<T> {
    return apiRequest<T>(endpoint);
}

export function apiPost<T>(endpoint: string, data?: unknown): Promise<T> {
    return apiRequest<T>(endpoint, {
        method: "POST",
        ...(data !== undefined ? { body: JSON.stringify(data) } : {}),
    });
}

export function apiPut<T>(endpoint: string, data: unknown): Promise<T> {
    return apiRequest<T>(endpoint, {
        method: "PUT",
        body: JSON.stringify(data),
    });
}

export function apiDelete(endpoint: string): Promise<void> {
    return apiRequest<void>(endpoint, {
        method: "DELETE",
    });
}

function isCsrfResponse(value: unknown): value is { csrfToken: string } {
    return !!value
        && typeof value === "object"
        && "csrfToken" in value
        && typeof value.csrfToken === "string"
        && value.csrfToken.length > 0;
}

function extractFieldErrors(value: unknown): Record<string, string> | undefined {
    if (!value || typeof value !== "object" || !("fieldErrors" in value)) {
        return undefined;
    }
    const raw = (value as { fieldErrors: unknown }).fieldErrors;
    if (!raw || typeof raw !== "object" || Array.isArray(raw)) {
        return undefined;
    }

    const result: Record<string, string> = {};
    let hasEntries = false;
    for (const [key, entry] of Object.entries(raw as Record<string, unknown>)) {
        if (typeof entry === "string" && entry.trim().length > 0) {
            result[key] = entry.trim();
            hasEntries = true;
        }
    }
    return hasEntries ? result : undefined;
}
