package com.wayfinder.core.service;

import com.wayfinder.core.db.SeedData;
import com.wayfinder.core.model.Booking;
import com.wayfinder.core.model.BookingResult;
import com.wayfinder.core.model.TransportOption;
import com.wayfinder.core.trip.CabOffer;
import com.wayfinder.core.trip.GapReport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TripServiceTest {
    @TempDir Path tmp;

    Path db;
    TripService trips;
    BookingService bookings;
    CabService cabs;
    TransportService flights;
    HotelService hotels;
    long tripId;

    record Scenario(Booking flight, Booking hotel) {}

    @BeforeEach
    void setUp() throws Exception {
        db = tmp.resolve("trip.db");
        SeedData.build(db);
        trips = new TripService(db);
        bookings = new BookingService(db);
        cabs = new CabService(db);
        flights = new TransportService(db, TransportService.Mode.FLIGHT);
        hotels = new HotelService(db);
        tripId = trips.createTrip(trips.createUser("Test User"));
        TestDb.exec(db, "UPDATE room_inventory SET rooms_left = 3 WHERE room_id = 1");   // Chennai hotel room
    }

    /** Morning flight Delhi to Chennai, then two nights in a Chennai hotel from the same afternoon. */
    private Scenario bookFlightAndHotel() throws Exception {
        TransportOption first = flights.search("Delhi", "Chennai", "2026-11-22").get(0);   // the 07:xx departure
        TestDb.exec(db, "UPDATE flights SET seats_left = 5 WHERE id = ?", first.id());
        Booking flight = assertInstanceOf(BookingResult.Success.class,
                flights.book(tripId, first.id())).booking();
        Booking hotel = assertInstanceOf(BookingResult.Success.class,
                hotels.book(tripId, 1, "2026-11-22", 2)).booking();
        return new Scenario(flight, hotel);
    }

    @Test
    void anEmptyTripHasNoGaps() throws Exception {
        assertTrue(trips.gaps(tripId).isClean());
    }

    @Test
    void flightPlusHotelLeadsToACabOfferThatCanBeBooked() throws Exception {
        Scenario s = bookFlightAndHotel();

        GapReport before = trips.gaps(tripId);
        assertTrue(before.issues().isEmpty());
        assertEquals(1, before.offers().size());
        CabOffer offer = before.offers().get(0);
        assertEquals(s.flight().destPlaceId(), offer.fromPlaceId());
        assertEquals(s.hotel().originPlaceId(), offer.toPlaceId());
        assertTrue(LocalDateTime.parse(offer.pickupTime()).isAfter(LocalDateTime.parse(s.flight().endTime())));

        assertInstanceOf(BookingResult.Success.class,
                cabs.book(tripId, offer.fromPlaceId(), offer.toPlaceId(), offer.pickupTime()));
        assertTrue(trips.gaps(tripId).isClean(), "booking the offered cab closes the gap");
    }

    @Test
    void cancellingAFlightFlagsItsCabButDoesNotCancelIt() throws Exception {
        Scenario s = bookFlightAndHotel();
        CabOffer offer = trips.gaps(tripId).offers().get(0);
        Booking cab = assertInstanceOf(BookingResult.Success.class,
                cabs.book(tripId, offer.fromPlaceId(), offer.toPlaceId(), offer.pickupTime())).booking();

        assertInstanceOf(BookingResult.Success.class, bookings.cancel(s.flight().id()));

        List<Booking> affected = trips.cabsAffectedBy(s.flight());
        assertEquals(List.of(cab.id()), affected.stream().map(Booking::id).toList());
        assertEquals("confirmed", bookings.find(cab.id()).orElseThrow().status(),
                "flagging is not cancelling: that is the user's call");
    }
}