package com.ct.otp;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/**
 * Counts code requests per IP address over the last hour, so one client can't text hundreds of numbers.
 *
 * <p>Kept in memory on purpose: it is a short-lived counter, not config or data, and losing it on a restart
 * only resets the hour. With more than one server each counts its own requests; the app-wide hourly cap in
 * {@link OtpService} (from the database) still holds.
 */
@Component
public class IpSendLimiter {

    private static final Duration WINDOW = Duration.ofHours(1);
    /** Beyond this many tracked IPs, old entries are swept on the next call. */
    private static final int SWEEP_AT = 10_000;

    private final Map<String, Deque<Instant>> sends = new HashMap<>();

    /** Records a send from this IP if it is under the limit; false when the IP has hit it. */
    public synchronized boolean tryAcquire(String ip, int maxPerHour, Instant now) {
        if (sends.size() > SWEEP_AT) {
            sends.values().forEach(times -> prune(times, now));
            sends.values().removeIf(Deque::isEmpty);
        }
        Deque<Instant> times = sends.computeIfAbsent(ip, key -> new ArrayDeque<>());
        prune(times, now);
        if (times.size() >= maxPerHour) {
            return false;
        }
        times.addLast(now);
        return true;
    }

    private static void prune(Deque<Instant> times, Instant now) {
        Instant cutoff = now.minus(WINDOW);
        while (!times.isEmpty() && !times.peekFirst().isAfter(cutoff)) {
            times.removeFirst();
        }
    }
}
