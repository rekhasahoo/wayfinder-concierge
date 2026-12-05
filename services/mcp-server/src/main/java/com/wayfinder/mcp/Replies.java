package com.wayfinder.mcp;

import com.wayfinder.core.model.Booking;
import com.wayfinder.core.model.BookingResult;

import java.util.LinkedHashMap;
import java.util.Map;

final class Replies {
    private Replies() {}

    static Map<String, Object> from(BookingResult result) {
        if (result instanceof BookingResult.Success s) {
            return booking(s.booking());
        }
        return rejected(((BookingResult.Rejected) result).reason());
    }

    static Map<String, Object> booking(Booking b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", true);
        m.put("bookingId", b.id());
        m.put("type", b.type());
        m.put("status", b.status());
        m.put("start", b.startTime());
        m.put("end", b.endTime());
        m.put("price", b.price());
        return m;
    }

    static Map<String, Object> rejected(BookingResult.Reason reason) {
        String hint = switch (reason) {
            case SOLD_OUT -> "Nothing left for that option. Search again and offer the user another time or date.";
            case NOT_FOUND -> "No such option. Use an id returned by a search tool; do not invent ids.";
            case TRIP_NOT_FOUND -> "Unknown trip id. Create one with create_trip first.";
            case ALREADY_CANCELLED -> "That booking is already cancelled. Nothing more to do.";
            case PLACE_NOT_FOUND -> "Unknown place id. Use ids returned by earlier tool results.";
            case INVALID_ROUTE -> "A cab can only connect two different places in the same city.";
        };
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", false);
        m.put("reason", reason.name());
        m.put("hint", hint);
        return m;
    }
}