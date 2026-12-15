package com.notify.collection;

import java.time.Clock;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** NTF-48, dev profile only: two active sources (read by DevNoticeFeed) until NTF-14 lets staff add them. */
@Component
@Profile("dev")
class DevSampleSources implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevSampleSources.class);

    private final ObituarySourceRepository sources;
    private final Clock clock;

    DevSampleSources(ObituarySourceRepository sources, Clock clock) {
        this.sources = sources;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (sources.count() > 0) {
            return;
        }
        sources.saveAll(List.of(
                new ObituarySource("La Presse", "https://example.com/notify-dev/feeds/la-presse", true, clock.instant()),
                new ObituarySource("Le Soleil", "https://example.com/notify-dev/feeds/le-soleil", true, clock.instant())));
        log.warn("DEV SAMPLE SOURCES loaded (2 fictional notice feeds) – local development only");
    }
}
