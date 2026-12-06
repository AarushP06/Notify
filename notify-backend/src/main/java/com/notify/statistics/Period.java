package com.notify.statistics;

public enum Period {
    SEVEN_DAYS("7d"), THIRTY_DAYS("30d"), NINETY_DAYS("90d");

    private final String value;

    Period(String value) {
        this.value = value;
    }

    public static Period from(String value) {
        for (Period period : values()) {
            if (period.value.equals(value)) return period;
        }
        throw new IllegalArgumentException("period must be 7d, 30d, or 90d");
    }
}
