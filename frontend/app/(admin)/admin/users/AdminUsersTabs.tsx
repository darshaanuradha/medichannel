"use client";

import { useState } from "react";
import AdminStaffManagement from "@/components/admin/AdminStaffManagement";
import AccountManager from "./AccountManager";

type AdminUsersTab = "accounts" | "activation-codes";

export default function AdminUsersTabs() {
    const [activeTab, setActiveTab] = useState<AdminUsersTab>("accounts");

    return (
        <>
            <div
                className="booking-actions"
                role="tablist"
                aria-label="User management sections"
                style={{ marginBottom: "18px" }}
            >
                <button
                    type="button"
                    role="tab"
                    aria-selected={activeTab === "accounts"}
                    className={
                        activeTab === "accounts"
                            ? "booking-button booking-button-primary"
                            : "booking-button"
                    }
                    onClick={() => setActiveTab("accounts")}
                >
                    All Accounts &amp; Password Resets
                </button>
                <button
                    type="button"
                    role="tab"
                    aria-selected={activeTab === "activation-codes"}
                    className={
                        activeTab === "activation-codes"
                            ? "booking-button booking-button-primary"
                            : "booking-button"
                    }
                    onClick={() => setActiveTab("activation-codes")}
                >
                    Staff Onboarding &amp; Activation Codes
                </button>
            </div>

            {activeTab === "accounts" ? <AccountManager /> : <AdminStaffManagement />}
        </>
    );
}
