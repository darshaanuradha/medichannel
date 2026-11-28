
const API_URL = "/api/v1";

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

        try {
            const errorData = await response.json();
            message = errorData.error || message;
        } catch {
            // Keep the default error message.
        }

        throw new Error(message);
    }

    if (response.status === 204) {
        return undefined as T;
    }

    return response.json();
}

export function apiGet<T>(endpoint: string): Promise<T> {
    return apiRequest<T>(endpoint);
}

export function apiPost<T>(endpoint: string, data: unknown): Promise<T> {
    return apiRequest<T>(endpoint, {
        method: "POST",
        body: JSON.stringify(data),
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
