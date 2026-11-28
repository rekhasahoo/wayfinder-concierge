package com.wayfinder.core.trip;

public record TripIssue(Kind kind, long afterBookingId, long beforeBookingId, String detail) {
    public enum Kind { DISCONNECTED, TOO_TIGHT, OVERLAP }
}