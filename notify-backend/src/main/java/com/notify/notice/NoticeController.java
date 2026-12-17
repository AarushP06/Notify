package com.notify.notice;

import com.notify.notice.NoticeResponses.NoticeDetails;
import com.notify.notice.NoticeResponses.NoticeSearchResponse;
import com.notify.notice.NoticeResponses.NoticeSummary;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import com.notify.security.Role;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * NTF-44: search collected obituary notices by name, and open one notice.
 * Public notices, so these endpoints are open to everyone (/api/public/**, see SecurityConfiguration).
 */
@RestController
@RequestMapping("/api/public/notices")
public class NoticeController {

    private final NoticeSearchService service;
    private final StaffNoticeSearchService staffSearch;

    public NoticeController(NoticeSearchService service, StaffNoticeSearchService staffSearch) {
        this.service = service;
        this.staffSearch = staffSearch;
    }

    @GetMapping
    public ResponseEntity<NoticeSearchResponse> search(@RequestParam(defaultValue = "") String name,
                                                      Authentication authentication) {
        boolean staff = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> Role.EMPLOYEE.authority().equals(a.getAuthority())
                        || Role.MANAGER.authority().equals(a.getAuthority()));
        var result = staff ? staffSearch.search(name, authentication.getName()) : service.search(name);
        var body = new NoticeSearchResponse(name.strip(), result.total(),
                result.notices().stream().map(NoticeSummary::from).toList());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    @GetMapping("/{id}")
    public ResponseEntity<NoticeDetails> notice(@PathVariable long id) {
        return service.find(id)
                .map(notice -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(NoticeDetails.from(notice)))
                .orElseGet(() -> ResponseEntity.notFound().cacheControl(CacheControl.noStore()).build());
    }

    @ExceptionHandler(InvalidNoticeSearchException.class)
    ProblemDetail invalidSearch(InvalidNoticeSearchException exception) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
        problem.setTitle("Invalid search");
        return problem;
    }
}
