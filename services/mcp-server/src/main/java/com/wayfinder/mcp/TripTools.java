package com.wayfinder.mcp;

import com.wayfinder.core.model.Booking;
import com.wayfinder.core.model.BookingResult;
import com.wayfinder.core.service.BookingService;
import com.wayfinder.core.service.TripService;
import com.wayfinder.core.trip.GapReport;
import org.springframework.ai.mcp.server.annotation.McpTool;
import org.springframework.ai.mcp.server.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

@Component
public class TripTools {
    private final TripService trips;
    private final BookingService bookings;

    public TripTools(DbLocation db) {
        this.trips = new TripService(db.path());
        this.bookings = new BookingService(db.path());
    }

    @McpTool(name = "create_trip",
            description = "Start a new trip for a traveller. Returns the tripId that every booking tool needs.")
    public Map<String, Object> createTrip(
            @McpToolParam(description = "The traveller's name", required = true) String travellerName)
            throws SQLException {
        long userId = trips.createUser(travellerName);
        long tripId = trips.createTrip(userId);
        return Map.of("ok", true, "tripId", tripId);
    }

    @McpTool(name = "find_trip_gaps",
            description = "Check a trip for places where the traveller needs a cab (for example airport to hotel) "
                    + "and for problems (too tight, overlapping, or different cities). Offers include a suggested "
                    + "pickup time and fare. Call it after every booking.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public GapReport findTripGaps(
            @McpToolParam(description = "Trip id from create_trip", required = true) long tripId)
            throws SQLException {
        return trips.gaps(tripId);
    }

    @McpTool(name = "cancel_booking",
            description = "Cancel a confirmed booking and release its inventory. Only call this after the user has "
                    + "explicitly confirmed. Cabs that depended on it are listed but never cancelled automatically.",
            annotations = @McpTool.McpAnnotations(destructiveHint = true))
    public Map<String, Object> cancelBooking(
            @McpToolParam(description = "Booking id returned by a book_* tool", required = true) long bookingId)
            throws SQLException {
        BookingResult result = bookings.cancel(bookingId);
        Map<String, Object> reply = Replies.from(result);
        if (result instanceof BookingResult.Success s) {
            List<Long> cabIds = trips.cabsAffectedBy(s.booking()).stream().map(Booking::id).toList();
            if (!cabIds.isEmpty()) {
                reply.put("affectedCabBookingIds", cabIds);
                reply.put("advice", "These cab bookings depended on the cancelled one. Ask the user whether to "
                        + "cancel them. Do not cancel them without asking.");
            }
        }
        return reply;
    }
}