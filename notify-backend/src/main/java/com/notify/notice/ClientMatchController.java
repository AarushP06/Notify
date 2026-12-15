package com.notify.notice;

import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Protected by the existing EMPLOYEE/MANAGER API role matrix. No client source selector is accepted. */
@RestController
@org.springframework.context.annotation.Profile({"dev", "test"})
public class ClientMatchController {
    private final ClientMatchService service;

    public ClientMatchController(ClientMatchService service) {
        this.service = service;
    }

    @GetMapping("/api/client-matches")
    public ResponseEntity<ClientMatchService.SearchResult> search(@RequestParam MultiValueMap<String, String> params) {
        if (params.keySet().stream().anyMatch(key -> !key.equals("name"))
                || (params.containsKey("name") && params.get("name").size() != 1)) {
            throw new InvalidNoticeSearchException("Only a single name search criterion is supported.");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.search(params.getFirst("name")));
    }

    @ExceptionHandler(InvalidNoticeSearchException.class)
    ProblemDetail invalidSearch(InvalidNoticeSearchException exception) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
        problem.setTitle("Invalid search");
        problem.setProperty("fieldErrors", Map.of("name", exception.getMessage()));
        return problem;
    }
}
