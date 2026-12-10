package com.medichannel.backend.service;

/**
 * AD-04 (proposed — pending TL-01/TL-02 approval): the audit actions the ADMIN audit view
 * accepts as filters. Each event stores only actor id, action, target type, target id and
 * time: never emails, names, passwords, tokens, hashes, ciphertext or clinical content.
 */
public enum AdminAuditAction {
    /** Written by both staff provisioning APIs. */
    STAFF_ACCOUNT_CREATED,
    /** Written by {@code /admin/staff-accounts} activation (StaffAccountCreationAuditWriter). */
    STAFF_ACCOUNT_ACTIVATED,
    /** Written by {@code /admin/staff-accounts} code reissue (StaffAccountCreationAuditWriter). */
    STAFF_ACTIVATION_CODE_REISSUED,
    ACCOUNT_ACTIVATED,
    ACCOUNT_DEACTIVATED,
    STAFF_PASSWORD_RESET,
    FIRST_LOGIN_PASSWORD_CHANGED;

    /** The only target type ADMIN events use today. */
    public static final String TARGET_USER = "USER";
}
