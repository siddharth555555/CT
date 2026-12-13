package com.ct.notify.dto;

import com.ct.notify.Notification;
import com.ct.notify.NotificationType;

import java.time.Instant;

/** @param link app route to open, like {@code #/projects/3/orders/12}; may be null */
public record NotificationResponse(Long id, NotificationType type, String title, String link, boolean read,
                                   Instant at) {

    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getLink(), n.getReadAt() != null,
                n.getCreatedAt());
    }
}
