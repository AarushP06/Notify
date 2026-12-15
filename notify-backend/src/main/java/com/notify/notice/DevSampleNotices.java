package com.notify.notice;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * NTF-44: fictional notices for local development, until NTF-48 collects real ones.
 * Only with the dev profile, and only into an empty table. Never real people or real client data.
 */
@Component
@Profile("dev")
@Order(1)
class DevSampleNotices implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevSampleNotices.class);
    private static final String SOURCE = NoticeResponses.DEVELOPMENT_NOTICE_PREFIX;

    private final ObituaryNoticeRepository repository;
    private final Clock clock;

    DevSampleNotices(ObituaryNoticeRepository repository) {
        this.repository = repository;
        this.clock = Clock.systemUTC();
    }

    @Override
    public void run(ApplicationArguments args) {
        if (repository.count() > 0) {
            return;
        }
        repository.saveAll(samples());
        log.warn("DEV SAMPLE NOTICES loaded ({} fictional obituary notices) – local development only",
                repository.count());
    }

    private List<ObituaryNotice> samples() {
        return List.of(
                notice("Jean Tremblay", 1948, "1948-03-12", "2026-10-21", "Laval", "Louise Gagnon",
                        "La Presse", "2026-10-23", 1,
                        "Jean Tremblay, age 78, of Laval, passed away peacefully on October 21, 2026. He was a devoted "
                        + "husband, father and grandfather who spent thirty years as a bus mechanic and loved fishing "
                        + "on the Rivière des Mille Îles. He is survived by his spouse Louise (born Gagnon), his "
                        + "children Marc and Sophie, and five grandchildren. Visitation will take place on Saturday, "
                        + "October 24, 2026, from 2 p.m. to 5 p.m. at Maison funéraire Lépine, Laval."),
                notice("Chantal Tremblay", 1955, "1955-05-08", "2026-10-20", "Québec", "Robert Roy",
                        "Le Soleil", "2026-10-22", 2,
                        "Chantal Tremblay, of Québec, died on October 20, 2026, at the age of 71. A retired teacher, "
                        + "she sang in her parish choir for forty years. Visitation will take place on Saturday from "
                        + "2 p.m. to 5 p.m. at the Maison funéraire Roy, Québec."),
                notice("Marc-André Tremblay", 1961, "2026-10-18", "Saguenay", "Le Quotidien", "2026-10-21", 3,
                        "Marc-André Tremblay, 65, of Chicoutimi, passed away on October 18, 2026. Beloved father of "
                        + "Émilie and Julien. In lieu of flowers, donations to the Heart and Stroke Foundation are "
                        + "appreciated."),
                notice("Raymond Tremblay", 1937, "2026-10-14", "Trois-Rivières", "Le Nouvelliste", "2026-10-17", 4,
                        "Raymond Tremblay, 89, of Trois-Rivières, died on October 14, 2026. Retired from the "
                        + "Canadian Pacific Railway, he was a proud grandfather and a passionate gardener."),
                notice("Céline Tremblay", 1949, "2026-10-09", "Montréal", "Le Devoir", "2026-10-12", 5,
                        "Céline Tremblay (born Côté), 77, of Montréal, passed away on October 9, 2026. She is survived "
                        + "by her husband Gilles, her daughters and her many friends from the Plateau."),
                notice("Gilles Gagnon", 1944, "2026-10-26", "Sherbrooke", "La Tribune", "2026-10-28", 6,
                        "Gilles Gagnon, 82, of Sherbrooke, died peacefully at home on October 26, 2026, surrounded by "
                        + "his family. A funeral service will be held at Église Saint-Michel."),
                notice("Hélène Côté", 1958, "2026-10-25", "Gatineau", "Le Droit", "2026-10-27", 7,
                        "Hélène Côté, 68, of Gatineau, passed away on October 25, 2026. A nurse for 35 years, she will "
                        + "be remembered for her kindness. The family will receive condolences on Friday."),
                notice("Pierre Bouchard", 1952, "2026-10-19", "Lévis", "Le Soleil", "2026-10-21", 8,
                        "Pierre Bouchard, 74, of Lévis, died on October 19, 2026. He leaves his wife Nicole, his son "
                        + "Mathieu and his granddaughter Léa."),
                notice("Isabelle O'Neill", 1966, "2026-10-11", "Montréal", "La Presse", "2026-10-14", 9,
                        "Isabelle O'Neill, 60, of Montréal, passed away on October 11, 2026, after a long illness "
                        + "faced with courage. A celebration of her life will be held later."),
                notice("Lucien Gagnon", null, "2026-09-30", null, "Le Journal de Montréal", "2026-10-03", 10,
                        "Lucien Gagnon died on September 30, 2026. Details of the service will follow."));
    }

    private ObituaryNotice notice(String name, Integer birthYear, String died, String city, String newspaper,
                                  String published, int number, String text) {
        return new ObituaryNotice(name, birthYear, LocalDate.parse(died), city, newspaper, LocalDate.parse(published),
                text, SOURCE + number, clock.instant());
    }

    private ObituaryNotice notice(String name, Integer birthYear, String born, String died, String city,
                                  String spouse, String newspaper, String published, int number, String text) {
        return new ObituaryNotice(name, birthYear, LocalDate.parse(born), LocalDate.parse(died), city, spouse,
                newspaper, LocalDate.parse(published), text, SOURCE + number, clock.instant());
    }
}
