package com.wayfinder.core.trip;

import java.util.Optional;

import com.wayfinder.core.model.CabQuote;

@FunctionalInterface
public interface RideQuoter {
    /** A cab quote between two places, or empty if no cab can make that ride. */
    Optional<CabQuote> quote(long fromPlaceId, long toPlaceId);
}