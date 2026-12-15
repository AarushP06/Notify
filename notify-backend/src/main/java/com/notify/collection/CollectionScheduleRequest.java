package com.notify.collection;

import java.time.LocalTime;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** A collection time of day, "HH:mm" in 24-hour time. */
public record CollectionScheduleRequest(
        @NotBlank(message = "Choose a collection time.")
        @Pattern(regexp = "([01]\\d|2[0-3]):[0-5]\\d", message = "Enter a time between 00:00 and 23:59.")
        String runTime) {

    LocalTime time() {
        return LocalTime.parse(runTime);
    }
}
