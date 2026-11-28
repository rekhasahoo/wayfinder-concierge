package com.wayfinder.core.trip;

import com.wayfinder.core.model.Booking;
import com.wayfinder.core.model.CabQuote;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Pure logic: no database, no LLM. Everything it needs is passed in. */
public final class GapDetector {
    private static final DateTimeFormatter ISO_MIN = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private GapDetector() {}

    /** Where the traveller is at the start and at the end of one booking. */
    private record Segment(long bookingId, String type, long from, long to,
                           LocalDateTime start, LocalDateTime end) {}

    public static GapReport analyse(List<Booking> bookings, RideQuoter quoter) {
        List<Segment> timeline = timeline(bookings);
        List<CabOffer> offers = new ArrayList<>();
        List<TripIssue> issues = new ArrayList<>();

        for (int i = 0; i + 1 < timeline.size(); i++) {
            Segment prev = timeline.get(i);
            Segment next = timeline.get(i + 1);

            if (next.start().isBefore(prev.end())) {
                issues.add(new TripIssue(TripIssue.Kind.OVERLAP, prev.bookingId(), next.bookingId(),
                        "Starts before the previous booking ends"));
                continue;
            }
            if (prev.to() == next.from()) {
                continue;   // already where we need to be
            }
            Optional<CabQuote> quote = quoter.quote(prev.to(), next.from());
            if (quote.isEmpty()) {
                issues.add(new TripIssue(TripIssue.Kind.DISCONNECTED, prev.bookingId(), next.bookingId(),
                        "No cab can connect these two places"));
                continue;
            }
            CabQuote q = quote.get();
            LocalDateTime earliest = prev.end().plusMinutes(minutesAfterArriving(prev.type()));
            LocalDateTime latest = next.start()
                    .minusMinutes(minutesBeforeStarting(next.type()))
                    .minusMinutes(q.durationMinutes());
            if (latest.isBefore(earliest)) {
                long short_ = Duration.between(latest, earliest).toMinutes();
                issues.add(new TripIssue(TripIssue.Kind.TOO_TIGHT, prev.bookingId(), next.bookingId(),
                        "Short by " + short_ + " minutes for a " + q.durationMinutes() + "-minute ride"));
                continue;
            }
            // After an arrival you are stranded, so go early. Leaving a hotel you can wait, so go late.
            LocalDateTime pickup = prev.type().equals("hotel") ? latest : earliest;
            offers.add(new CabOffer(prev.to(), next.from(), pickup.format(ISO_MIN), q,
                    prev.bookingId(), next.bookingId()));
        }
        return new GapReport(List.copyOf(offers), List.copyOf(issues));
    }

    private static List<Segment> timeline(List<Booking> bookings) {
        List<Segment> out = new ArrayList<>();
        for (Booking b : bookings) {
            if (!"confirmed".equals(b.status())) {
                continue;   // cancelled bookings don't exist as far as the timeline is concerned
            }
            LocalDateTime start = LocalDateTime.parse(b.startTime());
            LocalDateTime end = LocalDateTime.parse(b.endTime());
            if (b.type().equals("hotel")) {
                // Other bookings happen INSIDE a stay, so a stay becomes two moments.
                out.add(new Segment(b.id(), "hotel", b.originPlaceId(), b.destPlaceId(), start, start));
                out.add(new Segment(b.id(), "hotel", b.originPlaceId(), b.destPlaceId(), end, end));
            } else {
                out.add(new Segment(b.id(), b.type(), b.originPlaceId(), b.destPlaceId(), start, end));
            }
        }
        out.sort(Comparator.comparing(Segment::start).thenComparing(Segment::end));
        return out;
    }

    private static int minutesAfterArriving(String type) {
        return switch (type) {
            case "flight" -> 45;   // baggage and exit
            case "train" -> 15;
            default -> 0;
        };
    }

    private static int minutesBeforeStarting(String type) {
        return switch (type) {
            case "flight" -> 120;
            case "train" -> 45;
            case "restaurant" -> 10;
            default -> 0;
        };
    }
}