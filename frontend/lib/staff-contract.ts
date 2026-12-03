export type StaffRole = "DOCTOR" | "MANAGER";

export type StaffAccountStatus =
    | "PENDING_ACTIVATION"
    | "ACTIVE"
    | "DEACTIVATED";

export interface StaffAccountSummary {
    id: number;
    displayName: string;
    email: string;
    role: StaffRole;
    accountStatus: StaffAccountStatus;
    createdAt: string;
}

export interface StaffAccountPageResponse {
    content: StaffAccountSummary[];
    page: number;
    size: number;
    totalElements: number;
    totalPages: number;
}

export interface CreateStaffAccountRequest {
    displayName: string;
    email: string;
    role: StaffRole;
}

export interface CreatedStaffAccountResponse {
    id: number;
    displayName: string;
    email: string;
    role: StaffRole;
    accountStatus: StaffAccountStatus;
    activationCode: string;
    expiresAt: string;
}

export interface ReissuedStaffActivationCodeResponse {
    staffAccountId: number;
    activationCode: string;
    expiresAt: string;
}
