package com.notify.notice;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class NoticeControllerTests {
    private final NoticeSearchService publicSearch = mock(NoticeSearchService.class);
    private final StaffNoticeSearchService staffSearch = mock(StaffNoticeSearchService.class);
    private final NoticeController controller = new NoticeController(publicSearch, staffSearch);

    @Test
    void complexAuthorityWithoutAStringRoleUsesPublicSearchWithoutRecordingStaffActivity() {
        GrantedAuthority complexAuthority = () -> null;
        var authentication = UsernamePasswordAuthenticationToken.authenticated("visitor", null, List.of(complexAuthority));
        when(publicSearch.search("Example")).thenReturn(new NoticeSearchService.Result(0, List.of()));

        assertThat(controller.search("Example", authentication).getBody()).isNotNull();

        verify(publicSearch).search("Example");
        verifyNoInteractions(staffSearch);
    }

    @Test
    void complexAuthorityAlongsideEmployeeRoleStillRecordsTheAuthenticatedEmployeeSearch() {
        GrantedAuthority complexAuthority = () -> null;
        var authentication = UsernamePasswordAuthenticationToken.authenticated("employee", null,
                List.of(complexAuthority, new SimpleGrantedAuthority("ROLE_EMPLOYEE")));
        when(staffSearch.search("Example", "employee")).thenReturn(new NoticeSearchService.Result(0, List.of()));

        assertThat(controller.search("Example", authentication).getBody()).isNotNull();

        verify(staffSearch).search("Example", "employee");
        verifyNoInteractions(publicSearch);
    }
}
