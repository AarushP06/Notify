package com.notify.notice;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClientMatchServiceTests {
    private final NoticeSearchService notices = mock(NoticeSearchService.class);
    private final SyntheticClientCatalog clients = spy(new SyntheticClientCatalog());
    private final ClientMatchService service = new ClientMatchService(clients, notices);

    @Test void invalidCriteriaNeverAccessEitherSource() {
        for (String name : new String[]{null, "", "  ", "T", "123", "x".repeat(101)}) {
            assertThatThrownBy(() -> service.search(name)).isInstanceOf(InvalidNoticeSearchException.class);
        }
        verifyNoInteractions(notices, clients);
    }

    @Test void sameNoticeCanHaveMultipleCandidatesWithoutDeduplicatingPeopleByName() {
        var fixture = ClientMatchingRulesTests.notice("Jean Tremblay", 1948, "Laval");
        org.springframework.test.util.ReflectionTestUtils.setField(fixture, "id", 1L);
        when(notices.searchForMatching("Jean")).thenReturn(new NoticeSearchService.Result(1, List.of(fixture)));
        var result = service.search("Jean");
        assertThat(result.syntheticClients()).isTrue();
        assertThat(result.matches()).extracting(match -> match.client().id()).containsExactly("SYN-001", "SYN-002", "SYN-004");
        assertThat(result.conflicts()).extracting(match -> match.client().id()).containsExactly("SYN-003", "SYN-008");
        assertThat(result.matches()).allMatch(match -> match.noticeSource().equals("DEVELOPMENT_FIXTURE"));
        verify(notices).searchForMatching("Jean");
        verify(clients).profiles();
    }

    @Test void catalogIsImmutableAndHasOnlySyntheticIdentifiers() {
        assertThat(clients.profiles()).extracting(SyntheticClientCatalog.Profile::id).doesNotHaveDuplicates()
                .allMatch(id -> id.startsWith("SYN-"));
        assertThatThrownBy(() -> clients.profiles().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test void ordinaryStoredNoticesAreNotMisrepresentedAsDevelopmentFixturesOrVerifiedCollection() {
        for (String source : new String[]{null, "https://example.org/stored-notice"}) {
            var notice = ClientMatchingRulesTests.notice("Jean Tremblay", 1948, "Laval");
            org.springframework.test.util.ReflectionTestUtils.setField(notice, "id", 2L);
            org.springframework.test.util.ReflectionTestUtils.setField(notice, "sourceUrl", source);
            when(notices.searchForMatching("Jean")).thenReturn(new NoticeSearchService.Result(1, List.of(notice)));
            assertThat(service.search("Jean").matches()).allMatch(match -> match.noticeSource().equals("STORED_NOTICE"));
        }
    }
}
