package com.notify.notice;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ObituaryNoticeRepository extends JpaRepository<ObituaryNotice, Long> {
    Optional<ObituaryNotice> findBySourceUrl(String sourceUrl);

    /** Most recent deaths first. Spring Data escapes % and _ in the term. */
    List<ObituaryNotice> findTop500BySearchNameContainingOrderByDeathDateDescIdDesc(String term);

    /** NTF-48: a notice already collected from this address is not stored again. */
    boolean existsBySourceUrl(String sourceUrl);

    /** NTF-48: the notices one collection run collected. */
    List<ObituaryNotice> findTop200ByCollectionRunIdOrderByFullNameAscIdAsc(Long collectionRunId);
}
