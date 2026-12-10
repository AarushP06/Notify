package com.notify.notice;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NoticeSearchServiceTests {

    @Test
    void normalizeMatchesTheSearchNameColumn() {
        assertThat(NoticeSearchService.normalize("  Céline   TREMBLAY ")).isEqualTo("celine tremblay");
        assertThat(NoticeSearchService.normalize("Marc-André")).isEqualTo("marc andre");
        assertThat(NoticeSearchService.normalize("O'Neill")).isEqualTo("oneill");
        assertThat(NoticeSearchService.normalize("O’Neill")).isEqualTo("oneill");
    }

    @Test
    void excerptCutsLongNoticesAtAWord() {
        String text = "word ".repeat(100);
        String excerpt = NoticeResponses.excerpt(text);
        assertThat(excerpt).endsWith("…").hasSizeLessThanOrEqualTo(NoticeResponses.EXCERPT_LENGTH + 1);
        assertThat(NoticeResponses.excerpt("Short notice.")).isEqualTo("Short notice.");
    }
}
