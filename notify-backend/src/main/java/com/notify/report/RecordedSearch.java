package com.notify.report;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import jakarta.persistence.*;

@Entity
@Table(name = "notice_search_execution")
public class RecordedSearch {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "performed_by", nullable = false)
    private String performedBy;
    @Column(name = "executed_at", nullable = false)
    private Instant executedAt;
    @Column(nullable = false, length = 120)
    private String source;
    @Column(name = "total_found", nullable = false)
    private int totalFound;
    @ElementCollection
    @CollectionTable(name = "notice_search_result", joinColumns = @JoinColumn(name = "search_id"))
    @OrderBy("noticeId ASC")
    private List<RecordedNotice> notices = new ArrayList<>();

    protected RecordedSearch() { }

    public RecordedSearch(String performedBy, Instant executedAt, String source, int totalFound,
                          List<RecordedNotice> notices) {
        this.performedBy = performedBy;
        this.executedAt = executedAt;
        this.source = source;
        this.totalFound = totalFound;
        this.notices = new ArrayList<>(notices);
    }

    public Long getId() { return id; }
    public String getPerformedBy() { return performedBy; }
    public Instant getExecutedAt() { return executedAt; }
    public String getSource() { return source; }
    public int getTotalFound() { return totalFound; }
    public List<RecordedNotice> getNotices() { return List.copyOf(notices); }
}
