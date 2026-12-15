package com.notify.notice;

import java.util.List;
import org.springframework.stereotype.Component;

/** Closed, immutable fictional dataset. Never populated from portal accounts, imports or configuration. */
@Component
@org.springframework.context.annotation.Profile({"dev", "test"})
public final class SyntheticClientCatalog {
    public record Profile(String id, String fullName, Integer birthYear, String city) { }

    private static final List<Profile> PROFILES = List.of(
            new Profile("SYN-001", "Jean Tremblay", 1948, "Laval"),
            new Profile("SYN-002", "  JEAN TREMBLAY  ", 1948, " Laval "),
            new Profile("SYN-003", "Jean Tremblay", 1975, "Laval"),
            new Profile("SYN-004", "Jean Tremblay", null, null),
            new Profile("SYN-005", "Fictional Zzyx", 1980, "Laval"),
            new Profile("SYN-006", "Lucien Gagnon", 1940, "Montréal"),
            new Profile("SYN-007", "Céline Tremblay", 1949, "Montréal"),
            new Profile("SYN-008", "Jean Tremblay", 1948, "Québec"));

    public List<Profile> profiles() {
        return PROFILES;
    }
}
