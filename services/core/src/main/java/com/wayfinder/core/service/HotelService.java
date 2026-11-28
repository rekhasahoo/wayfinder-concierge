package com.wayfinder.core.service;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.wayfinder.core.db.Database;
import com.wayfinder.core.model.Booking;
import com.wayfinder.core.model.BookingResult;
import com.wayfinder.core.model.RoomOption;

public final class HotelService {
    private static final String CHECK_IN_TIME = "T14:00";
    private static final String CHECK_OUT_TIME = "T11:00";

    private final Path db;

    public HotelService(Path db) { this.db = db; }

    /** Rooms in a city that are free on EVERY night of the stay (checkIn = yyyy-MM-dd). */
    public List<RoomOption> search(String city, String checkIn, int nights) throws SQLException {
        requireNights(nights);
        LocalDate in = LocalDate.parse(checkIn);
        String sql = """
                SELECT r.id, p.name, r.room_type, r.price_per_night
                FROM rooms r
                JOIN places p ON p.id = r.hotel_place_id
                JOIN room_inventory i ON i.room_id = r.id
                WHERE lower(p.city) = lower(?)
                  AND i.date >= ? AND i.date < ? AND i.rooms_left > 0
                GROUP BY r.id
                HAVING COUNT(*) = ?
                ORDER BY r.price_per_night, p.name
                """;
        try (Connection c = Database.open(db); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, city);
            ps.setString(2, in.toString());
            ps.setString(3, in.plusDays(nights).toString());
            ps.setInt(4, nights);
            try (ResultSet rs = ps.executeQuery()) {
                List<RoomOption> out = new ArrayList<>();
                while (rs.next()) {
                    int perNight = rs.getInt(4);
                    out.add(new RoomOption(rs.getLong(1), rs.getString(2), rs.getString(3),
                            perNight, perNight * nights));
                }
                return out;
            }
        }
    }

    /** Books every night of the stay, or none of them. */
    public BookingResult book(long tripId, long roomId, String checkIn, int nights) throws SQLException {
        requireNights(nights);
        LocalDate in = LocalDate.parse(checkIn);
        String from = in.toString();
        String to = in.plusDays(nights).toString();   // check-out date, exclusive

        try (Connection c = Database.open(db)) {
            if (!BookingService.tripExists(c, tripId)) {
                return new BookingResult.Rejected(BookingResult.Reason.TRIP_NOT_FOUND);
            }
            c.setAutoCommit(false);
            try {
                // One statement takes a room for every night that still has one.
                int taken;
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE room_inventory SET rooms_left = rooms_left - 1 "
                                + "WHERE room_id = ? AND date >= ? AND date < ? AND rooms_left > 0")) {
                    ps.setLong(1, roomId);
                    ps.setString(2, from);
                    ps.setString(3, to);
                    taken = ps.executeUpdate();
                }
                if (taken < nights) {
                    // Some night was full or outside our inventory. Rolling back undoes the
                    // nights we did take, so a partial stay is never left behind.
                    c.rollback();
                    return new BookingResult.Rejected(roomExists(c, roomId)
                            ? BookingResult.Reason.SOLD_OUT
                            : BookingResult.Reason.NOT_FOUND);
                }
                long bookingId;
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT hotel_place_id, price_per_night FROM rooms WHERE id = ?")) {
                    ps.setLong(1, roomId);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        long hotel = rs.getLong(1);
                        int price = rs.getInt(2) * nights;
                        // staying somewhere doesn't move you: origin and destination are the same place
                        bookingId = BookingService.insert(c, tripId, "hotel",
                                from + CHECK_IN_TIME, to + CHECK_OUT_TIME, hotel, hotel,
                                "room:" + roomId + ":" + from + ":" + nights, price);
                    }
                }
                Booking booking = BookingService.load(c, bookingId);
                c.commit();
                return new BookingResult.Success(booking);
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        }
    }

    private static void requireNights(int nights) {
        if (nights < 1) {
            throw new IllegalArgumentException("nights must be at least 1");
        }
    }

    private static boolean roomExists(Connection c, long roomId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM rooms WHERE id = ?")) {
            ps.setLong(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }
}