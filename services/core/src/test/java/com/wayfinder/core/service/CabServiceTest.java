package com.wayfinder.core.service;

import com.wayfinder.core.db.SeedData;
import com.wayfinder.core.model.Booking;
import com.wayfinder.core.model.BookingResult;
import com.wayfinder.core.model.BookingResult.Reason;
import com.wayfinder.core.model.CabQuote;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CabServiceTest {
    @TempDir Path tmp;

    Path db;
    CabService cabs;
    BookingService bookings;
    long tripId;
    long chennaiAirport;
    long chennaiCentral;
    long delhiAirport;

    @BeforeEach
    void setUp() throws Exception {
        db = tmp.resolve("c.db");
        SeedData.build(db);
        cabs = new CabService(db);
        bookings = new BookingService(db);
        TripService trips = new TripService(db);
        tripId = trips.createTrip(trips.createUser("Test User"));
        chennaiAirport = placeId("Chennai Airport");
        chennaiCentral = placeId("Chennai Central");
        delhiAirport = placeId("Delhi Airport");
    }

    @Test
    void quoteIsPricedFromDistance() throws Exception {
        CabQuote q = cabs.quote(chennaiAirport, chennaiCentral).orElseThrow();
        assertTrue(q.distanceKm() > 20 && q.distanceKm() < 30, "airport is roughly 25 km out");
        assertEquals(50 + 14 * (int) Math.ceil(q.distanceKm()), q.fare());
        assertTrue(q.durationMinutes() >= 10);
    }

    @Test
    void quoteRejectsCrossCityAndSamePlace() throws Exception {
        assertTrue(cabs.quote(chennaiAirport, delhiAirport).isEmpty());
        assertTrue(cabs.quote(chennaiAirport, chennaiAirport).isEmpty());
    }

    @Test
    void bookingCreatesACabLeg() throws Exception {
        CabQuote q = cabs.quote(chennaiAirport, chennaiCentral).orElseThrow();
        Booking b = assertInstanceOf(BookingResult.Success.class,
                cabs.book(tripId, chennaiAirport, chennaiCentral, "2026-11-22T10:00")).booking();

        assertEquals("cab", b.type());
        assertEquals("confirmed", b.status());
        assertEquals("2026-11-22T10:00", b.startTime());
        assertEquals(LocalDateTime.parse(b.startTime()).plusMinutes(q.durationMinutes()),
                LocalDateTime.parse(b.endTime()));
        assertEquals(chennaiAirport, b.originPlaceId());
        assertEquals(chennaiCentral, b.destPlaceId());
        assertEquals(q.fare(), b.price());
    }

    @Test
    void invalidRoutesAndUnknownIdsAreRejected() throws Exception {
        assertEquals(new BookingResult.Rejected(Reason.INVALID_ROUTE),
                cabs.book(tripId, chennaiAirport, delhiAirport, "2026-11-22T10:00"));
        assertEquals(new BookingResult.Rejected(Reason.PLACE_NOT_FOUND),
                cabs.book(tripId, chennaiAirport, 999_999, "2026-11-22T10:00"));
        assertEquals(new BookingResult.Rejected(Reason.TRIP_NOT_FOUND),
                cabs.book(999_999, chennaiAirport, chennaiCentral, "2026-11-22T10:00"));
        assertEquals(0, TestDb.queryInt(db, "SELECT COUNT(*) FROM bookings"));
    }

    @Test
    void cancelWorksOnceAndOnlyOnce() throws Exception {
        Booking b = assertInstanceOf(BookingResult.Success.class,
                cabs.book(tripId, chennaiAirport, chennaiCentral, "2026-11-22T10:00")).booking();
        assertInstanceOf(BookingResult.Success.class, bookings.cancel(b.id()));
        assertEquals("cancelled", bookings.find(b.id()).orElseThrow().status());
        assertEquals(new BookingResult.Rejected(Reason.ALREADY_CANCELLED), bookings.cancel(b.id()));
    }

    private long placeId(String name) throws Exception {
        return TestDb.queryInt(db, "SELECT id FROM places WHERE name = ?", name);
    }
}