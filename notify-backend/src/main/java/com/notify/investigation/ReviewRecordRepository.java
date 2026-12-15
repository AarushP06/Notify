package com.notify.investigation;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** Saves and loads review records by case ID (ReviewRecordRepository in UC-10, Figure 61). */
public interface ReviewRecordRepository extends JpaRepository<ReviewRecord, UUID> {
}
