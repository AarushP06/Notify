package com.notify.match;

public enum MatchStrength {
    STRONG, POSSIBLE, WEAK;

    public static MatchStrength fromScore(int score) {
        if (score < 0 || score > 100) throw new IllegalArgumentException("Score must be between 0 and 100");
        return score >= 90 ? STRONG : score >= 60 ? POSSIBLE : WEAK;
    }
}
