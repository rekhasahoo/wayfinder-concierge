package com.wayfinder.core.model;

public record RoomOption(long roomId, String hotel, String roomType,
                         int pricePerNight, int totalPrice) {}