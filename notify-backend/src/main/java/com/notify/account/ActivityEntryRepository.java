package com.notify.account;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ActivityEntryRepository extends JpaRepository<ActivityEntry, Long> {

    List<ActivityEntry> findByUserAccountIdOrderByOccurredAtDescIdDesc(UUID userAccountId);
}
