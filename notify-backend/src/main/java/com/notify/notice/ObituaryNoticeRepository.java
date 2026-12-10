package com.notify.notice;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ObituaryNoticeRepository extends JpaRepository<ObituaryNotice, Long> {

    /** Most recent deaths first. Spring Data escapes % and _ in the term. */
    List<ObituaryNotice> findTop500BySearchNameContainingOrderByDeathDateDescIdDesc(String term);
}
