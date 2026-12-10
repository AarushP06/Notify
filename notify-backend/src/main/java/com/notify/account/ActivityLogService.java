package com.notify.account;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes the activity history (UC-05 "Record Activity"). Joins the caller's transaction. */
@Service
public class ActivityLogService {

    private static final Logger log = LoggerFactory.getLogger(ActivityLogService.class);

    public static final String ACCOUNT_CREATED = "ACCOUNT_CREATED";
    public static final String ACCOUNT_UPDATED = "ACCOUNT_UPDATED";
    public static final String ROLE_CHANGED = "ROLE_CHANGED";

    private final ActivityEntryRepository repository;

    public ActivityLogService(ActivityEntryRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public ActivityEntry record(UUID userAccountId, String action, String details, String performedBy, Instant now) {
        var entry = repository.save(new ActivityEntry(userAccountId, action, details, performedBy, now));
        // IDs only: no names or emails in the application log.
        log.info("Account activity {} on account {} by {}", action, userAccountId, performedBy);
        return entry;
    }

    @Transactional(readOnly = true)
    public List<ActivityEntry> history(UUID userAccountId) {
        return repository.findByUserAccountIdOrderByOccurredAtDescIdDesc(userAccountId);
    }
}
