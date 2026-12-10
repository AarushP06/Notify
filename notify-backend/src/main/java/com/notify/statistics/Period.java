package com.notify.statistics;

public enum Period {
    SEVEN_DAYS("7d", 7), THIRTY_DAYS("30d", 30), NINETY_DAYS("90d", 90);

    private final String value;
    private final int days;

    Period(String value, int days) {
        this.value = value;
        this.days = days;
    }

    public int days() {
        return days;
    }

    public static Period from(String value) {
        for (Period period : values()) {
            if (period.value.equals(value)) return period;
        }
        throw new IllegalArgumentException("period must be 7d, 30d, or 90d");
    }
}
