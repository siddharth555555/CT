package com.ct.otp;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

/** Login codes sent, one row per phone. */
public interface OtpChallengeRepository extends JpaRepository<OtpChallenge, Long> {

    Optional<OtpChallenge> findByPhone(String phone);

    /** Phones sent a code since the given time: the app-wide hourly send count. */
    long countBySentAtAfter(Instant since);
}
