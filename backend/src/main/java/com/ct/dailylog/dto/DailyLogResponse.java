package com.ct.dailylog.dto;

import com.ct.attachment.dto.AttachmentResponse;
import com.ct.dailylog.DailyLog;
import com.ct.dailylog.UsedItem;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * One day's site log.
 *
 * @param editable   whether the day can still be changed (config daily-log.edit-days)
 * @param loggedBy   user id of who first saved the day
 * @param updatedBy  user id of who saved it last
 */
public record DailyLogResponse(Long id, LocalDate date, String note, List<UsedItem> items,
                               List<AttachmentResponse> attachments, boolean editable, Long loggedBy,
                               Long updatedBy, Instant updatedAt) {

    public static DailyLogResponse from(DailyLog log, List<AttachmentResponse> attachments, boolean editable) {
        return new DailyLogResponse(log.getId(), log.getLogDate(), log.getNote(), log.getItems(), attachments,
                editable, log.getCreatedBy(), log.getUpdatedBy(), log.getUpdatedAt());
    }
}
