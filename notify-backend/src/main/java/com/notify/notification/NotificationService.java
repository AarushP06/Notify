package com.notify.notification;

import java.time.Clock;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** NTF-33: sends and lists staff notifications. Each person only ever sees their own. */
@Service
public class NotificationService {

    private final StaffNotificationRepository notifications;
    private final Clock clock;

    public NotificationService(StaffNotificationRepository notifications, Clock clock) {
        this.notifications = notifications;
        this.clock = clock;
    }

    /** Joins the caller's transaction, so the message exists only if the decision was saved. */
    @Transactional
    public void send(String recipient, StaffNotification.Kind kind, String message, String link) {
        notifications.save(new StaffNotification(recipient, kind, message, link, clock.instant()));
    }

    @Transactional(readOnly = true)
    public List<StaffNotification> forRecipient(String recipient) {
        return notifications.findTop50ByRecipientOrderByCreatedAtDescIdDesc(recipient);
    }

    /** @throws NotificationNotFoundException if it does not exist or belongs to someone else */
    @Transactional
    public StaffNotification markRead(long id, String recipient) {
        var notification = notifications.findByIdAndRecipient(id, recipient)
                .orElseThrow(NotificationNotFoundException::new);
        notification.markRead(clock.instant());
        return notification;
    }

    static class NotificationNotFoundException extends RuntimeException {
    }
}
