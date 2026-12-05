package com.wayfinder.mcp;

import com.wayfinder.core.model.TransportOption;
import com.wayfinder.core.service.TransportService;
import org.springframework.ai.mcp.server.annotation.McpTool;
import org.springframework.ai.mcp.server.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

@Component
public class TransportTools {
    private final TransportService trains;
    private final TransportService flights;

    public TransportTools(DbLocation db) {
        this.trains = new TransportService(db.path(), TransportService.Mode.TRAIN);
        this.flights = new TransportService(db.path(), TransportService.Mode.FLIGHT);
    }

    @McpTool(name = "search_trains",
            description = "Find trains between two cities on a date. Returns options with an id, times, price and "
                    + "seats left (0 means sold out). Use an option's id with book_train.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public List<TransportOption> searchTrains(
            @McpToolParam(description = "Departure city, e.g. Chennai", required = true) String originCity,
            @McpToolParam(description = "Arrival city, e.g. Bengaluru", required = true) String destinationCity,
            @McpToolParam(description = "Travel date as yyyy-MM-dd", required = true) String date)
            throws SQLException {
        return trains.search(originCity, destinationCity, date);
    }

    @McpTool(name = "search_flights",
            description = "Find flights between two cities on a date. Returns options with an id, times, price and "
                    + "seats left (0 means sold out). Use an option's id with book_flight.",
            annotations = @McpTool.McpAnnotations(readOnlyHint = true))
    public List<TransportOption> searchFlights(
            @McpToolParam(description = "Departure city, e.g. Delhi", required = true) String originCity,
            @McpToolParam(description = "Arrival city, e.g. Chennai", required = true) String destinationCity,
            @McpToolParam(description = "Travel date as yyyy-MM-dd", required = true) String date)
            throws SQLException {
        return flights.search(originCity, destinationCity, date);
    }

    @McpTool(name = "book_train",
            description = "Book ONE seat on a train found with search_trains. Only call this after the user has "
                    + "explicitly confirmed this exact booking.")
    public Map<String, Object> bookTrain(
            @McpToolParam(description = "Trip id from create_trip", required = true) long tripId,
            @McpToolParam(description = "Train id from search_trains", required = true) long trainId)
            throws SQLException {
        return Replies.from(trains.book(tripId, trainId));
    }

    @McpTool(name = "book_flight",
            description = "Book ONE seat on a flight found with search_flights. Only call this after the user has "
                    + "explicitly confirmed this exact booking.")
    public Map<String, Object> bookFlight(
            @McpToolParam(description = "Trip id from create_trip", required = true) long tripId,
            @McpToolParam(description = "Flight id from search_flights", required = true) long flightId)
            throws SQLException {
        return Replies.from(flights.book(tripId, flightId));
    }
}