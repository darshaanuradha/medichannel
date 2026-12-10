package com.medichannel.backend.service;

import java.sql.SQLException;
import org.hibernate.exception.ConstraintViolationException;

final class UniqueConstraintViolationClassifier {

    static final String EMAIL_HMAC_UNIQUE_CONSTRAINT = "users_email_hmac_key";
    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";

    private UniqueConstraintViolationClassifier() {
    }

    static boolean isEmailHmacViolation(Throwable exception) {
        return hasUniqueConstraintViolation(exception, EMAIL_HMAC_UNIQUE_CONSTRAINT);
    }

    static boolean hasUniqueConstraintViolation(Throwable exception, String targetConstraintName) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraintViolation
                    && UNIQUE_VIOLATION_SQL_STATE.equals(
                            constraintViolation.getSQLException().getSQLState())) {
                String constraintName = constraintViolation.getConstraintName();
                if (targetConstraintName.equals(constraintName)) {
                    return true;
                }
            }

            if (cause instanceof SQLException sqlException
                    && UNIQUE_VIOLATION_SQL_STATE.equals(sqlException.getSQLState())
                    && sqlException.getMessage() != null
                    && sqlException.getMessage().contains(
                            "unique constraint \"" + targetConstraintName + "\"")) {
                return true;
            }
        }
        return false;
    }

    static boolean isUniqueViolation(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException constraintViolation
                    && UNIQUE_VIOLATION_SQL_STATE.equals(
                            constraintViolation.getSQLException().getSQLState())) {
                return true;
            }
            if (cause instanceof SQLException sqlException
                    && UNIQUE_VIOLATION_SQL_STATE.equals(sqlException.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
