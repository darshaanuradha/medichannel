"use client";

import { useCallback, useReducer, useState } from "react";
import StaffAccountList from "@/components/admin/StaffAccountList";
import ReissuedActivationCodeDisplay from "@/components/admin/ReissuedActivationCodeDisplay";
import StaffCreateForm from "@/components/admin/StaffCreateForm";
import {
    initialStaffCodeLifecycleState,
    staffCodeLifecycleReducer,
} from "@/components/admin/staff-code-lifecycle";
import type { ReissuedStaffActivationCodeResponse } from "@/lib/staff-contract";

export default function AdminStaffManagement() {
    const [refreshVersion, setRefreshVersion] = useState(0);
    const [clearCodeVersion, setClearCodeVersion] = useState(0);
    const [codeLifecycle, dispatchCodeLifecycle] = useReducer(
        staffCodeLifecycleReducer,
        initialStaffCodeLifecycleState,
    );

    const handleUnauthorized = useCallback(() => {
        setClearCodeVersion((current) => current + 1);
        dispatchCodeLifecycle({ type: "unauthorized" });
    }, []);

    const refreshStaffList = useCallback(() => {
        setRefreshVersion((current) => current + 1);
    }, []);

    const handleCreated = useCallback((accountId: number) => {
        dispatchCodeLifecycle({ type: "creation-succeeded", accountId });
        refreshStaffList();
    }, [refreshStaffList]);

    const handleCreationCodeDismissed = useCallback((accountId: number) => {
        dispatchCodeLifecycle({ type: "creation-dismissed", accountId });
    }, []);

    const handleReissueStarting = useCallback((accountId: number) => {
        dispatchCodeLifecycle({ type: "reissue-confirmed", accountId });
    }, []);

    const handleReissued = useCallback((response: ReissuedStaffActivationCodeResponse) => {
        dispatchCodeLifecycle({ type: "reissue-succeeded", response });
        refreshStaffList();
    }, [refreshStaffList]);

    return (
        <>
            <div className="content-panel">
                <StaffCreateForm
                    key={clearCodeVersion}
                    onCreated={handleCreated}
                    onCodeDismissed={handleCreationCodeDismissed}
                    onUnauthorized={handleUnauthorized}
                    invalidatedCodeAccountId={codeLifecycle.invalidatedCreatedAccountId}
                />
            </div>
            <div className="content-panel">
                {codeLifecycle.reissuedCode && (
                    <ReissuedActivationCodeDisplay
                        response={codeLifecycle.reissuedCode}
                        onDismiss={() => dispatchCodeLifecycle({ type: "replacement-dismissed" })}
                    />
                )}
                <StaffAccountList
                    refreshVersion={refreshVersion}
                    onUnauthorized={handleUnauthorized}
                    onReissued={handleReissued}
                    onReissueStarting={handleReissueStarting}
                    onRefreshList={refreshStaffList}
                />
            </div>
        </>
    );
}
