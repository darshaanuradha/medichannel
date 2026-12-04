
const API_URL = "/api/v1";

export class ApiError extends Error {
    readonly status: number;
    readonly retryAfter: number | null;

    constructor(status: number, message: string, retryAfter: number | null = null) {
        super(message);
        this.name = "ApiError";
        this.status = status;
        this.retryAfter = retryAfter;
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
            throw new Error("Unable to start a secure request. Please try again.");
        }
        headers.set("X-CSRF-Token", csrfBody.csrfToken);
    }

    const hasBody = options.body !== undefined;
    const requestHeaders = new Headers(headers);
    if (hasBody && !requestHeaders.has("Content-Type")) {
        requestHeaders.set("Content-Type", "application/json");
    } else if (!hasBody && method !== "POST" && !requestHeaders.has("Content-Type")) {
        requestHeaders.set("Content-Type", "application/json");
    }

    const response = await fetch(`${API_URL}${endpoint}`, {
        ...options,
        headers: requestHeaders,
        credentials: "same-origin",
        cache: "no-store",
    });

    if (!response.ok) {
        throw await apiErrorFromResponse(response);
    }

    if (response.status === 204) {
        return undefined as T;
    }

    const bodyText = await response.text();
    if (!bodyText) {
        return undefined as T;
    }

    const contentType = response.headers.get("content-type");
    if (!contentType?.toLowerCase().includes("application/json")) {
        throw new ApiError(response.status, "API returned an invalid response");
    }

    try {
        return JSON.parse(bodyText) as T;
    } catch {
        throw new ApiError(response.status, "API returned an invalid response");
    }
}

export function apiGet<T>(endpoint: string): Promise<T> {
    return apiRequest<T>(endpoint);
}

export function apiPost<T>(endpoint: string, data?: unknown): Promise<T> {
    const body = data === undefined ? undefined : JSON.stringify(data);
    return apiRequest<T>(endpoint, {
        method: "POST",
        body,
    });
}

export function apiPut<T>(endpoint: string, data: unknown): Promise<T> {
    return apiRequest<T>(endpoint, {
        method: "PUT",
        body: JSON.stringify(data),
    });
}

export function apiPatch<T>(endpoint: string, data: unknown): Promise<T> {
    return apiRequest<T>(endpoint, {
        method: "PATCH",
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

async function apiErrorFromResponse(response: Response): Promise<ApiError> {
    const fallbackMessage = `API Error: ${response.status}`;
    const retryAfter = parseRetryAfter(response.headers.get("retry-after"));
    let message = fallbackMessage;
    const contentType = response.headers.get("content-type");

    if (contentType?.toLowerCase().includes("application/json")) {
        try {
            const body: unknown = await response.json();
            if (isSafeErrorResponse(body)) {
                message = body.error;
            }
        } catch {
            // Keep the generic status message for malformed or unreadable JSON.
        }
    }

    return new ApiError(response.status, message, retryAfter);
}

function isSafeErrorResponse(value: unknown): value is { error: string } {
    return !!value
        && typeof value === "object"
        && "error" in value
        && typeof value.error === "string"
        && value.error.trim().length > 0;
}

function parseRetryAfter(value: string | null): number | null {
    if (!value || !/^[1-9]\d*$/.test(value)) {
        return null;
    }
    const seconds = Number(value);
    if (!Number.isSafeInteger(seconds) || seconds > 3600) {
        return null;
    }
    return seconds;
}
