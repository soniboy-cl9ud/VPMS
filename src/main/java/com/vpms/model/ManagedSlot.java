package com.vpms.model;

/** Configuration and occupancy are separate: a disabled slot may still contain a vehicle. */
public record ManagedSlot(long id, String code, VehicleCategory category, boolean enabled,
                          String availability, String plate) { }
