package com.wayfinder.core.model;

public record CabQuote(long fromPlaceId, long toPlaceId, double distanceKm,
                       int durationMinutes, int fare) {}