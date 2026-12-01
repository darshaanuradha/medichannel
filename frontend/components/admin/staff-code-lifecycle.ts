import type {
    CreatedStaffAccountResponse,
    ReissuedStaffActivationCodeResponse,
} from "@/lib/staff-contract";

export interface StaffCodeLifecycleState {
    createdAccountId: number | null;
    invalidatedCreatedAccountId: number | null;
    reissuedCode: ReissuedStaffActivationCodeResponse | null;
}

export const initialStaffCodeLifecycleState: StaffCodeLifecycleState = {
    createdAccountId: null,
    invalidatedCreatedAccountId: null,
    reissuedCode: null,
};

export function removeInvalidatedCreatedResponse(
    created: CreatedStaffAccountResponse | null,
    invalidatedAccountId: number | null,
): CreatedStaffAccountResponse | null {
    return created?.id === invalidatedAccountId ? null : created;
}

export type StaffCodeLifecycleAction =
    | { type: "creation-succeeded"; accountId: number }
    | { type: "creation-dismissed"; accountId: number }
    | { type: "reissue-confirmed"; accountId: number }
    | { type: "reissue-succeeded"; response: ReissuedStaffActivationCodeResponse }
    | { type: "replacement-dismissed" }
    | { type: "unauthorized" };

export function staffCodeLifecycleReducer(
    state: StaffCodeLifecycleState,
    action: StaffCodeLifecycleAction,
): StaffCodeLifecycleState {
    switch (action.type) {
        case "creation-succeeded":
            return {
                ...state,
                createdAccountId: action.accountId,
                invalidatedCreatedAccountId: null,
            };
        case "creation-dismissed":
            return state.createdAccountId === action.accountId
                ? {
                    ...state,
                    createdAccountId: null,
                    invalidatedCreatedAccountId: null,
                }
                : state;
        case "reissue-confirmed":
            return {
                ...state,
                invalidatedCreatedAccountId: state.createdAccountId === action.accountId
                    ? action.accountId
                    : state.invalidatedCreatedAccountId,
                reissuedCode: null,
            };
        case "reissue-succeeded":
            return {
                ...state,
                invalidatedCreatedAccountId:
                    state.createdAccountId === action.response.staffAccountId
                        ? action.response.staffAccountId
                        : state.invalidatedCreatedAccountId,
                reissuedCode: action.response,
            };
        case "replacement-dismissed":
            return { ...state, reissuedCode: null };
        case "unauthorized":
            return initialStaffCodeLifecycleState;
    }
}

export function visibleCreatedActivationCode(
    created: CreatedStaffAccountResponse | null,
    invalidatedAccountId: number | null,
): CreatedStaffAccountResponse | null {
    return created && created.id !== invalidatedAccountId ? created : null;
}
