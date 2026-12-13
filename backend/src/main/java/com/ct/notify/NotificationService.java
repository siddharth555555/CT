package com.ct.notify;

import com.ct.common.ApiException;
import com.ct.common.ErrorCode;
import com.ct.common.PageResponse;
import com.ct.notify.dto.NotificationResponse;
import com.ct.notify.dto.PushSubscriptionRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * In-app alerts (the bell) and browser push. {@link #notify} saves the alert in the caller's transaction,
 * so it disappears if the change it reports is rolled back, and pushes only after the commit.
 */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final PushSubscriptionRepository subscriptions;
    private final PushSender pushSender;

    public NotificationService(NotificationRepository notifications, PushSubscriptionRepository subscriptions,
                               PushSender pushSender) {
        this.notifications = notifications;
        this.subscriptions = subscriptions;
        this.pushSender = pushSender;
    }

    /** Alerts a user; does nothing for null (e.g. a supplier who never logged in). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void notify(Long userId, NotificationType type, String title, String link) {
        if (userId == null) {
            return;
        }
        notifications.save(new Notification(userId, type, title, link));
        afterCommit(userId);
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(Long userId, int page, int size) {
        Page<Notification> result = notifications.findByUserIdOrderByIdDesc(userId, PageRequest.of(page, size));
        return PageResponse.of(result, NotificationResponse::from);
    }

    @Transactional(readOnly = true)
    public long unread(Long userId) {
        return notifications.countByUserIdAndReadAtIsNull(userId);
    }

    @Transactional
    public void markRead(Long userId, Long id) {
        notifications.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOTIFICATION_NOT_FOUND))
                .markRead();
    }

    @Transactional
    public void markAllRead(Long userId) {
        notifications.markAllRead(userId, Instant.now());
    }

    /** Saves this browser for push; the same browser moves to whoever signs in on it. */
    @Transactional
    public void subscribe(Long userId, PushSubscriptionRequest request) {
        subscriptions.findByEndpoint(request.endpoint()).ifPresentOrElse(
                existing -> existing.reassign(userId, request.p256dh(), request.auth()),
                () -> subscriptions.save(new PushSubscription(userId, request.endpoint(), request.p256dh(),
                        request.auth())));
    }

    @Transactional
    public void unsubscribe(Long userId, String endpoint) {
        subscriptions.findByEndpoint(endpoint)
                .filter(s -> s.getUserId().equals(userId))
                .ifPresent(subscriptions::delete);
    }

    public String publicKey() {
        return pushSender.publicKey();
    }

    /** Pushes once per user per transaction, after it commits. */
    private void afterCommit(Long userId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return;
        }
        String key = "ct.push.users";
        @SuppressWarnings("unchecked")
        Set<Long> pending = (Set<Long>) TransactionSynchronizationManager.getResource(key);
        if (pending == null) {
            Set<Long> users = new HashSet<>();
            TransactionSynchronizationManager.bindResource(key, users);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    TransactionSynchronizationManager.unbindResourceIfPossible(key);
                    if (status == STATUS_COMMITTED) {
                        users.forEach(NotificationService.this::push);
                    }
                }
            });
            pending = users;
        }
        pending.add(userId);
    }

    private void push(Long userId) {
        List<PushSubscription> list = subscriptions.findByUserId(userId);
        for (PushSubscription subscription : list) {
            if (!pushSender.send(subscription)) {
                subscriptions.delete(subscription);
            }
        }
    }
}
