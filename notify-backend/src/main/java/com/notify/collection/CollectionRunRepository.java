package com.notify.collection;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CollectionRunRepository extends JpaRepository<CollectionRun, Long> {

    List<CollectionRun> findTop10ByOrderByStartedAtDescIdDesc();

    boolean existsByStatus(CollectionRunStatus status);

    List<CollectionRun> findByStatus(CollectionRunStatus status);
}
