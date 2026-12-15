package com.notify.collection;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CollectionRunSourceRepository extends JpaRepository<CollectionRunSource, Long> {

    List<CollectionRunSource> findByRunIdOrderByIdAsc(Long runId);
}
