package com.medichannel.backend.service;

/**
 * Thrown when a booking breaks one of the booking rules (BR-03 to BR-05).
 */
public class BookingException extends RuntimeException {

    public enum Reason {
        SESSION_NOT_FOUND,
        SESSION_NOT_OPEN,
        UNSUPPORTED_SESSION_TYPE,
        BOOKING_CLOSED,
        ALREADY_BOOKED,
        SESSION_FULL
    }

    private final Reason reason;

    public BookingException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
