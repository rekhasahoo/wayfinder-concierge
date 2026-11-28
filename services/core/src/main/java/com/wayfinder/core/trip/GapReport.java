package com.wayfinder.core.trip;

import java.util.List;

public record GapReport(List<CabOffer> offers, List<TripIssue> issues) {
    public boolean isClean() {
        return offers.isEmpty() && issues.isEmpty();
    }
}