package com.notify.notification;

import java.time.Instant;
import java.util.List;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * NTF-33: the signed-in staff member's notifications (employees and managers: the default API rule in
 * SecurityConfiguration). Nobody can read or mark someone else's.
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService service;

    public NotificationController(NotificationService service) {
        this.service = service;
    }

    public record NotificationResponse(long id, StaffNotification.Kind kind, String message, String link,
                                       Instant createdAt, boolean read) {
        static NotificationResponse of(StaffNotification notification) {
            return new NotificationResponse(notification.getId(), notification.getKind(), notification.getMessage(),
                    notification.getLink(), notification.getCreatedAt(), notification.getReadAt() != null);
        }
    }

    @GetMapping
    public ResponseEntity<List<NotificationResponse>> list(Authentication authentication) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.forRecipient(authentication.getName()).stream().map(NotificationResponse::of).toList());
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<NotificationResponse> markRead(@PathVariable long id, Authentication authentication) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(NotificationResponse.of(service.markRead(id, authentication.getName())));
    }

    @ExceptionHandler({NotificationService.NotificationNotFoundException.class,
            MethodArgumentTypeMismatchException.class})
    ProblemDetail notFound() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "This notification does not exist.");
    }
}
