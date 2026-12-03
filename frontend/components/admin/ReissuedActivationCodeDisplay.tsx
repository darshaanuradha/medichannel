"use client";

import { useState } from "react";
import type { ReissuedStaffActivationCodeResponse } from "@/lib/staff-contract";

export async function copyReissuedActivationCode(
    code: string,
    clipboard: Pick<Clipboard, "writeText"> | undefined,
): Promise<boolean> {
    if (!clipboard) {
        return false;
    }
    try {
        await clipboard.writeText(code);
        return true;
    } catch {
        return false;
    }
}

export function formatReissuedCodeExpiry(expiresAt: string): string {
    const date = new Date(expiresAt);
    return Number.isNaN(date.getTime()) ? "Expiry time unavailable" : date.toLocaleString();
}

export default function ReissuedActivationCodeDisplay({
    response,
    onDismiss,
}: {
    response: ReissuedStaffActivationCodeResponse;
    onDismiss: () => void;
}) {
    const [copyMessage, setCopyMessage] = useState("");

    async function handleCopy() {
        const copied = await copyReissuedActivationCode(
            response.activationCode,
            typeof navigator !== "undefined" ? navigator.clipboard : undefined,
        );
        setCopyMessage(
            copied
                ? "Replacement activation code copied."
                : "Clipboard access failed. The code remains visible for manual copying.",
        );
    }

    return (
        <div
            className="staff-code-panel staff-reissued-code-panel"
            role="region"
            aria-labelledby="staff-reissued-code-title"
            aria-live="polite"
        >
            <h4 id="staff-reissued-code-title">Replacement activation code</h4>
            <p>
                The previous code is invalid. This replacement is displayed only once;
                transfer it securely to the staff member.
            </p>
            <p>
                <strong>Expires:</strong> {formatReissuedCodeExpiry(response.expiresAt)}
            </p>
            <code className="staff-code-value">{response.activationCode}</code>
            <div className="staff-code-actions">
                <button
                    type="button"
                    className="secondary-button"
                    onClick={() => void handleCopy()}
                >
                    Copy
                </button>
                <button
                    type="button"
                    className="secondary-button"
                    onClick={onDismiss}
                >
                    Dismiss
                </button>
            </div>
            {copyMessage && (
                <p className="staff-create-hint" role="status">{copyMessage}</p>
            )}
        </div>
    );
}
