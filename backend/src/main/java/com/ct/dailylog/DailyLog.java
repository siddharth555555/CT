package com.ct.dailylog;

import com.ct.common.BaseEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * A project's site log for one day (roadmap F18): the material used and an optional note. There is
 * at most one per project and day; saving the day again replaces its items and note, so the phone
 * form always sends the whole day.
 *
 * <p>The project is kept as a plain id (foreign key in the DB): logs are always read by project.
 */
@Entity
@Table(name = "daily_log")
public class DailyLog extends BaseEntity {

    @Column(name = "project_id", nullable = false, updatable = false)
    private Long projectId;

    @Column(name = "log_date", nullable = false, updatable = false)
    private LocalDate logDate;

    @Column(name = "note", length = 500)
    private String note;

    @ElementCollection
    @CollectionTable(name = "daily_log_item", joinColumns = @JoinColumn(name = "daily_log_id"))
    @OrderBy("item ASC, unit ASC")
    private List<UsedItem> items = new ArrayList<>();

    protected DailyLog() {
        // for JPA
    }

    DailyLog(Long projectId, LocalDate logDate) {
        this.projectId = projectId;
        this.logDate = logDate;
    }

    /** Replaces the day's items and note with what the site sent. */
    void record(List<UsedItem> newItems, String newNote) {
        items.clear();
        items.addAll(newItems);
        note = newNote;
    }

    public Long getProjectId() {
        return projectId;
    }

    public LocalDate getLogDate() {
        return logDate;
    }

    public String getNote() {
        return note;
    }

    public List<UsedItem> getItems() {
        return List.copyOf(items);
    }
}
