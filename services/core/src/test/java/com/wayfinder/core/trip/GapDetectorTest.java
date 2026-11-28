package com.wayfinder.core.trip;

import com.wayfinder.core.model.Booking;
import com.wayfinder.core.model.CabQuote;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GapDetectorTest {
    // Place ids. Anything >= FAR is "another city", so no cab can reach it.
    static final long AIRPORT = 1, HOTEL = 2, STATION = 3, RESTAURANT = 4, FAR = 9;

    // Every ride in these tests takes 40 minutes and costs 500.
    static final RideQuoter QUOTER = (from, to) ->
            (from >= FAR || to >= FAR)
                    ? Optional.empty()
                    : Optional.of(new CabQuote(from, to, 20.0, 40, 500));

    @Test
    void landingThenHotelOffersACabAfterTheBaggageBuffer() {
        GapReport report = GapDetector.analyse(List.of(
                leg(1, "flight", "confirmed", "2026-11-22T07:00", "2026-11-22T09:30", FAR, AIRPORT),
                leg(2, "hotel", "confirmed", "2026-11-22T14:00", "2026-11-24T11:00", HOTEL, HOTEL)), QUOTER);

        assertTrue(report.issues().isEmpty());
        assertEquals(1, report.offers().size());
        CabOffer offer = report.offers().get(0);
        assertEquals(AIRPORT, offer.fromPlaceId());
        assertEquals(HOTEL, offer.toPlaceId());
        assertEquals("2026-11-22T10:15", offer.pickupTime());   // landing 09:30 + 45 minutes
        assertEquals(500, offer.quote().fare());
        assertEquals(1, offer.afterBookingId());
        assertEquals(2, offer.beforeBookingId());
    }

    @Test
    void hotelThenTrainPicksUpAtTheLatestSensibleTime() {
        GapReport report = GapDetector.analyse(List.of(
                leg(1, "hotel", "confirmed", "2026-11-22T14:00", "2026-11-24T11:00", HOTEL, HOTEL),
                leg(2, "train", "confirmed", "2026-11-24T17:00", "2026-11-24T20:00", STATION, FAR)), QUOTER);

        assertEquals(1, report.offers().size());
        CabOffer offer = report.offers().get(0);
        assertEquals(HOTEL, offer.fromPlaceId());
        assertEquals(STATION, offer.toPlaceId());
        assertEquals("2026-11-24T15:35", offer.pickupTime());   // 17:00 - 45 min buffer - 40 min ride
    }

    @Test
    void dinnerInsideAStayNeedsARideOutAndARideBack() {
        GapReport report = GapDetector.analyse(List.of(
                leg(1, "hotel", "confirmed", "2026-11-22T14:00", "2026-11-25T11:00", HOTEL, HOTEL),
                leg(2, "restaurant", "confirmed", "2026-11-23T20:00", "2026-11-23T21:30",
                        RESTAURANT, RESTAURANT)), QUOTER);

        assertTrue(report.issues().isEmpty());
        assertEquals(2, report.offers().size());

        CabOffer out = report.offers().get(0);
        assertEquals(HOTEL, out.fromPlaceId());
        assertEquals(RESTAURANT, out.toPlaceId());
        assertEquals("2026-11-23T19:10", out.pickupTime());     // 20:00 - 10 min - 40 min ride

        CabOffer back = report.offers().get(1);
        assertEquals(RESTAURANT, back.fromPlaceId());
        assertEquals(HOTEL, back.toPlaceId());
        assertEquals("2026-11-23T21:30", back.pickupTime());    // as soon as dinner ends
    }

    @Test
    void anExistingCabClosesTheGap() {
        GapReport report = GapDetector.analyse(List.of(
                leg(1, "flight", "confirmed", "2026-11-22T07:00", "2026-11-22T09:30", FAR, AIRPORT),
                leg(3, "cab", "confirmed", "2026-11-22T10:15", "2026-11-22T10:55", AIRPORT, HOTEL),
                leg(2, "hotel", "confirmed", "2026-11-22T14:00", "2026-11-24T11:00", HOTEL, HOTEL)), QUOTER);

        assertTrue(report.isClean());
    }

    @Test
    void cancelledBookingsAreIgnored() {
        GapReport report = GapDetector.analyse(List.of(
                leg(1, "flight", "cancelled", "2026-11-22T07:00", "2026-11-22T09:30", FAR, AIRPORT),
                leg(2, "hotel", "confirmed", "2026-11-22T14:00", "2026-11-24T11:00", HOTEL, HOTEL)), QUOTER);

        assertTrue(report.isClean());
    }

    @Test
    void aTightConnectionIsFlaggedInsteadOfOffered() {
        GapReport report = GapDetector.analyse(List.of(
                leg(1, "flight", "confirmed", "2026-11-22T07:00", "2026-11-22T09:30", FAR, AIRPORT),
                leg(2, "hotel", "confirmed", "2026-11-22T10:30", "2026-11-23T11:00", HOTEL, HOTEL)), QUOTER);

        assertTrue(report.offers().isEmpty());
        assertEquals(1, report.issues().size());
        TripIssue issue = report.issues().get(0);
        assertEquals(TripIssue.Kind.TOO_TIGHT, issue.kind());
        assertTrue(issue.detail().contains("25"), "latest pickup 09:50 vs earliest 10:15 = 25 minutes short");
    }

    @Test
    void placesInDifferentCitiesAreDisconnected() {
        GapReport report = GapDetector.analyse(List.of(
                leg(1, "flight", "confirmed", "2026-11-22T07:00", "2026-11-22T09:30", AIRPORT, FAR),
                leg(2, "hotel", "confirmed", "2026-11-22T14:00", "2026-11-24T11:00", HOTEL, HOTEL)), QUOTER);

        assertTrue(report.offers().isEmpty());
        assertEquals(TripIssue.Kind.DISCONNECTED, report.issues().get(0).kind());
    }

    @Test
    void overlappingBookingsAreFlagged() {
        GapReport report = GapDetector.analyse(List.of(
                leg(1, "restaurant", "confirmed", "2026-11-22T12:00", "2026-11-22T13:30",
                        RESTAURANT, RESTAURANT),
                leg(2, "train", "confirmed", "2026-11-22T13:00", "2026-11-22T16:00", STATION, FAR)), QUOTER);

        assertTrue(report.offers().isEmpty());
        assertEquals(TripIssue.Kind.OVERLAP, report.issues().get(0).kind());
    }

    private static Booking leg(long id, String type, String status, String start, String end,
                               long from, long to) {
        return new Booking(id, 1, type, status, start, end, from, to, type, 0);
    }
}