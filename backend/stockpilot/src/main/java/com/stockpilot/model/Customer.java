package com.stockpilot.model;

public record Customer(long id, String name, String email, String phone, String address, boolean active) {
}
