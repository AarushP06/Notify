package com.notify.notification;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StaffNotificationRepository extends JpaRepository<StaffNotification, Long> {

    List<StaffNotification> findTop50ByRecipientOrderByCreatedAtDescIdDesc(String recipient);

    Optional<StaffNotification> findByIdAndRecipient(long id, String recipient);
}
