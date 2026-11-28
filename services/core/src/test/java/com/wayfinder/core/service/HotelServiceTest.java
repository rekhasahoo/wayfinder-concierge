package com.wayfinder.core.service;

import com.wayfinder.core.db.SeedData;
import com.wayfinder.core.model.Booking;
import com.wayfinder.core.model.BookingResult;
import com.wayfinder.core.model.BookingResult.Reason;
import com.wayfinder.core.model.RoomOption;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HotelServiceTest {
    // Room 1 is the first room the seeder creates: Chennai, "Grand Palm", standard.
    static final long ROOM = 1;

    @TempDir Path tmp;

    Path db;
    HotelService hotels;
    BookingService bookings;
    long tripId;

    @BeforeEach
    void setUp() throws Exception {
        db = tmp.resolve("h.db");
        SeedData.build(db);
        hotels = new HotelService(db);
        bookings = new BookingService(db);
        TripService trips = new TripService(db);
        tripId = trips.createTrip(trips.createUser("Test User"));
        // make the room's availability known instead of random
        TestDb.exec(db, "UPDATE room_inventory SET rooms_left = 3 WHERE room_id = ?", ROOM);
    }

    @Test
    void searchOnlyReturnsRoomsFreeOnEveryNight() throws Exception {
        TestDb.exec(db, "UPDATE room_inventory SET rooms_left = 0 WHERE room_id = ? AND date = ?",
                ROOM, "2026-11-23");
        assertFalse(roomIds(hotels.search("Chennai", "2026-11-22", 2)).contains(ROOM));
        assertTrue(roomIds(hotels.search("Chennai", "2026-11-22", 1)).contains(ROOM));
    }

    @Test
    void multiNightBookingTakesEveryNight() throws Exception {
        int perNight = TestDb.queryInt(db, "SELECT price_per_night FROM rooms WHERE id = ?", ROOM);

        Booking b = assertInstanceOf(BookingResult.Success.class,
                hotels.book(tripId, ROOM, "2026-11-22", 3)).booking();

        assertEquals("hotel", b.type());
        assertEquals("2026-11-22T14:00", b.startTime());
        assertEquals("2026-11-25T11:00", b.endTime());
        assertEquals("room:1:2026-11-22:3", b.inventoryRef());
        assertEquals(b.originPlaceId(), b.destPlaceId());
        assertEquals(perNight * 3, b.price());
        assertEquals(2, left("2026-11-22"));
        assertEquals(2, left("2026-11-23"));
        assertEquals(2, left("2026-11-24"));
        assertEquals(3, left("2026-11-25"), "the check-out night is not part of the stay");
    }

    @Test
    void oneFullNightRollsBackTheWholeStay() throws Exception {
        TestDb.exec(db, "UPDATE room_inventory SET rooms_left = 0 WHERE room_id = ? AND date = ?",
                ROOM, "2026-11-23");

        assertEquals(new BookingResult.Rejected(Reason.SOLD_OUT),
                hotels.book(tripId, ROOM, "2026-11-22", 3));

        assertEquals(3, left("2026-11-22"), "night 1 must not stay held");
        assertEquals(3, left("2026-11-24"), "night 3 must not stay held");
        assertEquals(0, TestDb.queryInt(db, "SELECT COUNT(*) FROM bookings"));
    }

    @Test
    void cancelGivesBackEveryNight() throws Exception {
        Booking b = assertInstanceOf(BookingResult.Success.class,
                hotels.book(tripId, ROOM, "2026-11-22", 2)).booking();
        assertEquals(2, left("2026-11-22"));

        assertInstanceOf(BookingResult.Success.class, bookings.cancel(b.id()));
        assertEquals(3, left("2026-11-22"));
        assertEquals(3, left("2026-11-23"));
        assertEquals(new BookingResult.Rejected(Reason.ALREADY_CANCELLED), bookings.cancel(b.id()));
        assertEquals(3, left("2026-11-22"), "a second cancel must not refund again");
    }

    @Test
    void stayRunningPastTheInventoryIsRejectedWithoutSideEffects() throws Exception {
        // the seeder creates inventory for 2026-11-22 .. 2026-11-29 only
        assertEquals(new BookingResult.Rejected(Reason.SOLD_OUT),
                hotels.book(tripId, ROOM, "2026-11-28", 3));
        assertEquals(3, left("2026-11-28"));
        assertEquals(3, left("2026-11-29"));
    }

    @Test
    void zeroNightsIsAProgrammerError() {
        assertThrows(IllegalArgumentException.class, () -> hotels.book(tripId, ROOM, "2026-11-22", 0));
    }

    private int left(String date) throws Exception {
        return TestDb.queryInt(db,
                "SELECT rooms_left FROM room_inventory WHERE room_id = ? AND date = ?", ROOM, date);
    }

    private static List<Long> roomIds(List<RoomOption> options) {
        return options.stream().map(RoomOption::roomId).toList();
    }
}