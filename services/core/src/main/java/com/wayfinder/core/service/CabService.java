package com.wayfinder.core.service;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

import com.wayfinder.core.db.Database;
import com.wayfinder.core.geo.Geo;
import com.wayfinder.core.model.Booking;
import com.wayfinder.core.model.BookingResult;
import com.wayfinder.core.model.CabQuote;

public final class CabService {
    private static final double AVG_SPEED_KMH = 30.0;   // urban average, a documented assumption
    private static final DateTimeFormatter ISO_MIN = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private record Place(String city, double lat, double lon) {}

    private record Priced(CabQuote quote, BookingResult.Reason problem) {}

    private final Path db;

    public CabService(Path db) { this.db = db; }

    /** Price and duration for a ride; empty if the route is not serviceable. Read-only. */
    public Optional<CabQuote> quote(long fromPlaceId, long toPlaceId) throws SQLException {
        try (Connection c = Database.open(db)) {
            return Optional.ofNullable(price(c, fromPlaceId, toPlaceId).quote());
        }
    }

    /** Books a ride. pickupTime is yyyy-MM-ddTHH:mm. */
    public BookingResult book(long tripId, long fromPlaceId, long toPlaceId, String pickupTime)
            throws SQLException {
        LocalDateTime pickup = LocalDateTime.parse(pickupTime);   // malformed input is a caller bug
        try (Connection c = Database.open(db)) {
            if (!BookingService.tripExists(c, tripId)) {
                return new BookingResult.Rejected(BookingResult.Reason.TRIP_NOT_FOUND);
            }
            Priced priced = price(c, fromPlaceId, toPlaceId);
            if (priced.problem() != null) {
                return new BookingResult.Rejected(priced.problem());
            }
            CabQuote q = priced.quote();
            // No inventory to guard, so this is one INSERT. A single statement is atomic by itself.
            long id = BookingService.insert(c, tripId, "cab",
                    pickup.format(ISO_MIN), pickup.plusMinutes(q.durationMinutes()).format(ISO_MIN),
                    fromPlaceId, toPlaceId, "cab", q.fare());
            Booking booking = BookingService.load(c, id);
            return new BookingResult.Success(booking);
        }
    }

    private static Priced price(Connection c, long fromId, long toId) throws SQLException {
        Place from = place(c, fromId);
        Place to = place(c, toId);
        if (from == null || to == null) {
            return new Priced(null, BookingResult.Reason.PLACE_NOT_FOUND);
        }
        if (fromId == toId || !from.city().equalsIgnoreCase(to.city())) {
            return new Priced(null, BookingResult.Reason.INVALID_ROUTE);
        }
        int[] rates = fleetRates(c, from.city());
        if (rates == null) {
            return new Priced(null, BookingResult.Reason.INVALID_ROUTE);   // no cab service in that city
        }
        double km = Geo.haversineKm(from.lat(), from.lon(), to.lat(), to.lon());
        int billedKm = Math.max(1, (int) Math.ceil(km));
        int minutes = Math.max(10, (int) Math.ceil(km / AVG_SPEED_KMH * 60));
        return new Priced(new CabQuote(fromId, toId, km, minutes, rates[0] + rates[1] * billedKm), null);
    }

    private static Place place(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT city, lat, lon FROM places WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new Place(rs.getString(1), rs.getDouble(2), rs.getDouble(3)) : null;
            }
        }
    }

    private static int[] fleetRates(Connection c, String city) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT base_fare, per_km FROM cab_fleet WHERE city = ?")) {
            ps.setString(1, city);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new int[]{rs.getInt(1), rs.getInt(2)} : null;
            }
        }
    }
}