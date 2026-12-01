"use client";

import { useCallback, useState } from "react";
import StaffAccountList from "@/components/admin/StaffAccountList";
import StaffCreateForm from "@/components/admin/StaffCreateForm";

export default function AdminStaffManagement() {
    const [refreshVersion, setRefreshVersion] = useState(0);
    const [clearCodeVersion, setClearCodeVersion] = useState(0);

    const handleUnauthorized = useCallback(() => {
        setClearCodeVersion((current) => current + 1);
    }, []);

    const handleCreated = useCallback(() => {
        setRefreshVersion((current) => current + 1);
    }, []);

    return (
        <>
            <div className="content-panel">
                <StaffCreateForm
                    key={clearCodeVersion}
                    onCreated={handleCreated}
                />
            </div>
            <div className="content-panel">
                <StaffAccountList
                    refreshVersion={refreshVersion}
                    onUnauthorized={handleUnauthorized}
                />
            </div>
        </>
    );
}
