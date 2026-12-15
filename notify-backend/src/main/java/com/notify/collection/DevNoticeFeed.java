package com.notify.collection;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * NTF-48, dev profile only: a stand-in for real feeds, so scheduled runs can be tried locally.
 * Each day every source "publishes" two to four fictional notices; the same day gives the same
 * notices (same addresses), so running twice a day collects nothing new the second time.
 * Never real people or real client data.
 */
@Component
@Profile("dev")
@Primary
class DevNoticeFeed implements NoticeFeed {

    private static final String[] FIRST = {"Gisèle", "Normand", "Huguette", "Réjean", "Lise", "Gaétan", "Jocelyne",
            "Fernand"};
    private static final String[] LAST = {"Bergeron", "Lavoie", "Fortin", "Gauthier", "Morin", "Ouellet", "Pelletier",
            "Bélanger"};
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH);
    private static final String[] CITIES = {"Longueuil", "Laval", "Québec", "Sherbrooke", "Saint-Lambert"};

    private final Clock clock;
    private final ZoneId zone;

    DevNoticeFeed(Clock clock, @Value("${notify.timezone:America/Toronto}") String timezone) {
        this.clock = clock;
        this.zone = ZoneId.of(timezone);
    }

    @Override
    public List<CollectedNotice> fetch(ObituarySource source) {
        LocalDate today = LocalDate.now(clock.withZone(zone));
        long seed = today.toEpochDay() * 31 + source.getId();
        int count = 2 + (int) Math.floorMod(seed, 3L);
        List<CollectedNotice> notices = new ArrayList<>();
        for (int number = 0; number < count; number++) {
            int pick = (int) Math.floorMod(seed + number * 7L, (long) FIRST.length);
            String name = FIRST[pick] + " " + LAST[(pick + number + 3) % LAST.length];
            int age = 60 + (int) Math.floorMod(seed + number, 35L);
            String city = CITIES[(pick + number) % CITIES.length];
            LocalDate died = today.minusDays(1 + number);
            notices.add(new CollectedNotice(name, died.getYear() - age, died, city, today,
                    "%s, %d, of %s, passed away on %s. Fictional notice for local development only."
                            .formatted(name, age, city, LONG_DATE.format(died)),
                    "https://example.com/notify-dev/collected/%d/%s/%d".formatted(source.getId(), today, number)));
        }
        return notices;
    }
}
