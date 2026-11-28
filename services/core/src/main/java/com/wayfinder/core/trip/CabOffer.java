package com.wayfinder.core.trip;

import com.wayfinder.core.model.CabQuote;

public record CabOffer(long fromPlaceId, long toPlaceId, String pickupTime, CabQuote quote,
                       long afterBookingId, long beforeBookingId) {}