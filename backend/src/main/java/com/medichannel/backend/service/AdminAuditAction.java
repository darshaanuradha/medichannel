package com.medichannel.backend.service;

import java.util.Set;

/**
 * Audit actions and target entity types accepted by the ADMIN audit query view (FR-021).
 * Events store operational metadata only — never PII, credentials, or clinical content.
 */
public enum AdminAuditAction {
    STAFF_ACCOUNT_CREATED,
    STAFF_ACCOUNT_ACTIVATED,
    STAFF_ACTIVATION_CODE_REISSUED,
    ACCOUNT_ACTIVATED,
    ACCOUNT_DEACTIVATED,
    ACCOUNT_UNLOCKED,
    STAFF_PASSWORD_RESET,
    FIRST_LOGIN_PASSWORD_CHANGED,
    LOGIN_SUCCEEDED,
    LOGIN_FAILED,
    CONSULTATION_OPENED,
    SESSION_CREATED,
    SESSION_UPDATED,
    SESSION_DELAYED,
    SESSION_CANCELLED,
    APPOINTMENT_ARRIVED,
    PAYMENT_RECORDED,
    WALK_IN_APPOINTMENT_CREATED,
    NOTICE_CREATED,
    NOTICE_UPDATED,
    NOTICE_PUBLISHED,
    NOTICE_UNPUBLISHED,
    NOTICE_DELETED,
    FEEDBACK_APPROVED,
    FEEDBACK_HIDDEN,
    FEEDBACK_DELETED;

    public static final String TARGET_USER = "USER";

    public static final Set<String> ALLOWED_TARGET_TYPES = Set.of(
            "USER",
            "SESSION",
            "APPOINTMENT",
            "CONSULTATION",
            "PAYMENT",
            "NOTICE",
            "FEEDBACK");
}
