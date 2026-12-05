package com.wayfinder.mcp;

import com.wayfinder.core.db.Database;
import com.wayfinder.core.db.SeedData;
import com.wayfinder.core.model.TransportOption;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ToolsTest {
    @TempDir Path tmp;

    Path file;
    TripTools tripTools;
    TransportTools transportTools;

    @BeforeEach
    void setUp() throws Exception {
        file = tmp.resolve("mcp.db");
        SeedData.build(file);
        DbLocation db = new DbLocation(file);
        tripTools = new TripTools(db);
        transportTools = new TransportTools(db);
    }

    @Test
    void searchReturnsOptionsWithIds() throws Exception {
        List<TransportOption> found = transportTools.searchTrains("Chennai", "Bengaluru", "2026-11-22");
        assertEquals(2, found.size());
        assertTrue(found.get(0).id() > 0);
    }

    @Test
    void bookingReturnsABookingIdAndTheSeatIsGone() throws Exception {
        long tripId = newTrip();
        long trainId = firstTrainId();
        setSeats(trainId, 3);

        Map<String, Object> reply = transportTools.bookTrain(tripId, trainId);

        assertEquals(true, reply.get("ok"));
        assertEquals("train", reply.get("type"));
        assertNotNull(reply.get("bookingId"));
        assertEquals(2, seats(trainId));
    }

    @Test
    void soldOutComesBackAsAReplyWithAHint() throws Exception {
        long trainId = firstTrainId();
        setSeats(trainId, 0);

        Map<String, Object> reply = transportTools.bookTrain(newTrip(), trainId);

        assertEquals(false, reply.get("ok"));
        assertEquals("SOLD_OUT", reply.get("reason"));
        assertTrue(reply.get("hint").toString().contains("another"));
    }

    @Test
    void cancelReportsTheStatusAndHasNoAffectedCabsHere() throws Exception {
        long trainId = firstTrainId();
        setSeats(trainId, 3);
        Map<String, Object> booked = transportTools.bookTrain(newTrip(), trainId);

        Map<String, Object> cancelled = tripTools.cancelBooking((Long) booked.get("bookingId"));

        assertEquals(true, cancelled.get("ok"));
        assertEquals("cancelled", cancelled.get("status"));
        assertFalse(cancelled.containsKey("affectedCabBookingIds"));
        assertEquals(3, seats(trainId));
    }

    @Test
    void anEmptyTripHasNoGaps() throws Exception {
        assertTrue(tripTools.findTripGaps(newTrip()).isClean());
    }

    // ---- helpers ----

    private long newTrip() throws SQLException {
        return (Long) tripTools.createTrip("Test User").get("tripId");
    }

    private long firstTrainId() throws SQLException {
        return transportTools.searchTrains("Chennai", "Bengaluru", "2026-11-22").get(0).id();
    }

    private void setSeats(long trainId, int seats) throws SQLException {
        try (Connection c = Database.open(file);
             PreparedStatement ps = c.prepareStatement("UPDATE train_schedules SET seats_left = ? WHERE id = ?")) {
            ps.setInt(1, seats);
            ps.setLong(2, trainId);
            ps.executeUpdate();
        }
    }

    private int seats(long trainId) throws SQLException {
        try (Connection c = Database.open(file);
             PreparedStatement ps = c.prepareStatement("SELECT seats_left FROM train_schedules WHERE id = ?")) {
            ps.setLong(1, trainId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }
}