package com.notify.notice;

import com.notify.notice.NoticeResponses.NoticeDetails;
import com.notify.notice.NoticeResponses.NoticeSearchResponse;
import com.notify.notice.NoticeResponses.NoticeSummary;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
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

    public NoticeController(NoticeSearchService service) {
        this.service = service;
    }

    @GetMapping
    public ResponseEntity<NoticeSearchResponse> search(@RequestParam(defaultValue = "") String name) {
        var result = service.search(name);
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
