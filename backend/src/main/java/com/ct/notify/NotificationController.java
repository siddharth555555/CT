package com.ct.notify;

import com.ct.common.PageResponse;
import com.ct.notify.dto.NotificationResponse;
import com.ct.notify.dto.PushSubscriptionRequest;
import com.ct.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** The logged-in user's alerts (the bell) and browser push. */
@RestController
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping("/me/notifications")
    public PageResponse<NotificationResponse> list(@RequestParam(defaultValue = "0") @Min(0) int page,
                                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return notificationService.list(CurrentUser.id(), page, size);
    }

    @GetMapping("/me/notifications/unread-count")
    public Map<String, Long> unread() {
        return Map.of("count", notificationService.unread(CurrentUser.id()));
    }

    @PostMapping("/me/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable @Positive Long id) {
        notificationService.markRead(CurrentUser.id(), id);
    }

    @PostMapping("/me/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readAll() {
        notificationService.markAllRead(CurrentUser.id());
    }

    /** The key a browser needs to subscribe; {@code key} is null when push is off on this server. */
    @GetMapping("/me/push-key")
    public Map<String, String> pushKey() {
        String key = notificationService.publicKey();
        return key == null ? java.util.Collections.singletonMap("key", null) : Map.of("key", key);
    }

    @PostMapping("/me/push-subscriptions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void subscribe(@Valid @RequestBody PushSubscriptionRequest request) {
        notificationService.subscribe(CurrentUser.id(), request);
    }

    @DeleteMapping("/me/push-subscriptions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsubscribe(@RequestParam @NotBlank String endpoint) {
        notificationService.unsubscribe(CurrentUser.id(), endpoint);
    }
}
