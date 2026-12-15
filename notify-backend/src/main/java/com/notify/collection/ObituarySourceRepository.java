package com.notify.collection;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ObituarySourceRepository extends JpaRepository<ObituarySource, Long> {

    List<ObituarySource> findByActiveTrueOrderByNameAscIdAsc();

    long countByActiveTrue();
}
