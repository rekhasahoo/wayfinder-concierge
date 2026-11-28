package com.wayfinder.core.service;

import com.wayfinder.core.db.Database;
import com.wayfinder.core.model.Booking;
import com.wayfinder.core.trip.GapDetector;
import com.wayfinder.core.trip.GapReport;
import com.wayfinder.core.trip.RideQuoter;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public final class TripService {
    /** How close in time (and place) a cab must be to a booking to count as depending on it. */
    private static final int DEPENDENCY_WINDOW_MINUTES = 360;

    private final Path db;
    private final CabService cabs;

    public TripService(Path db) {
        this.db = db;
        this.cabs = new CabService(db);
    }

    public long createUser(String name) throws SQLException {
        try (Connection c = Database.open(db);
             PreparedStatement ps = c.prepareStatement("INSERT INTO users(name) VALUES (?)")) {
            ps.setString(1, name);
            ps.executeUpdate();
            return Database.lastInsertId(c);
        }
    }

    public long createTrip(long userId) throws SQLException {
        try (Connection c = Database.open(db);
             PreparedStatement ps = c.prepareStatement("INSERT INTO trips(user_id) VALUES (?)")) {
            ps.setLong(1, userId);
            ps.executeUpdate();
            return Database.lastInsertId(c);
        }
    }

    /** All bookings of a trip, cancelled ones included, earliest first. */
    public List<Booking> bookings(long tripId) throws SQLException {
        try (Connection c = Database.open(db)) {
            List<Long> ids = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id FROM bookings WHERE trip_id = ? ORDER BY start_time, id")) {
                ps.setLong(1, tripId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) ids.add(rs.getLong(1));
                }
            }
            List<Booking> out = new ArrayList<>();
            for (long id : ids) out.add(BookingService.load(c, id));
            return out;
        }
    }

    /** Cab offers and problems for the trip as it stands now. */
    public GapReport gaps(long tripId) throws SQLException {
        RideQuoter quoter = (from, to) -> {
            try {
                return cabs.quote(from, to);
            } catch (SQLException e) {
                throw new IllegalStateException(e);
            }
        };
        return GapDetector.analyse(bookings(tripId), quoter);
    }

    /**
     * Confirmed cabs of the same trip that only made sense because of {@code cancelled}: ones that
     * pick up where it ended, shortly after, or drop off where it began, shortly before.
     * This only FLAGS them. Cancelling is the user's decision.
     */
    public List<Booking> cabsAffectedBy(Booking cancelled) throws SQLException {
        LocalDateTime start = LocalDateTime.parse(cancelled.startTime());
        LocalDateTime end = LocalDateTime.parse(cancelled.endTime());
        List<Booking> affected = new ArrayList<>();
        for (Booking b : bookings(cancelled.tripId())) {
            if (!b.type().equals("cab") || !b.status().equals("confirmed") || b.id() == cancelled.id()) {
                continue;
            }
            LocalDateTime cabStart = LocalDateTime.parse(b.startTime());
            LocalDateTime cabEnd = LocalDateTime.parse(b.endTime());
            boolean pickupAfter = b.originPlaceId() == cancelled.destPlaceId()
                    && !cabStart.isBefore(end)
                    && !cabStart.isAfter(end.plusMinutes(DEPENDENCY_WINDOW_MINUTES));
            boolean dropoffBefore = b.destPlaceId() == cancelled.originPlaceId()
                    && !cabEnd.isAfter(start)
                    && !cabEnd.isBefore(start.minusMinutes(DEPENDENCY_WINDOW_MINUTES));
            if (pickupAfter || dropoffBefore) {
                affected.add(b);
            }
        }
        return affected;
    }
}