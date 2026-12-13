package com.ct.notify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPrivateKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/**
 * Web Push with VAPID (RFC 8292) and no payload, so no message encryption is needed: the push only wakes
 * the service worker, which then reads the newest alert from the API. Keys come from env vars
 * APP_VAPID_PUBLIC_KEY / APP_VAPID_PRIVATE_KEY (base64url, uncompressed P-256 public key and raw private key).
 */
@Component
@ConditionalOnProperty(name = "app.push.provider", havingValue = "vapid")
public class VapidPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(VapidPushSender.class);
    private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();

    private final String publicKey;
    private final PrivateKey privateKey;
    private final String subject;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public VapidPushSender(@Value("${app.push.vapid.public-key}") String publicKey,
                           @Value("${app.push.vapid.private-key}") String privateKey,
                           @Value("${app.push.vapid.subject}") String subject) throws Exception {
        if (publicKey.isBlank() || privateKey.isBlank()) {
            throw new IllegalStateException("APP_VAPID_PUBLIC_KEY and APP_VAPID_PRIVATE_KEY are needed for push");
        }
        this.publicKey = publicKey;
        this.subject = subject;
        AlgorithmParameters params = AlgorithmParameters.getInstance("EC");
        params.init(new ECGenParameterSpec("secp256r1"));
        ECParameterSpec curve = params.getParameterSpec(ECParameterSpec.class);
        BigInteger d = new BigInteger(1, Base64.getUrlDecoder().decode(privateKey));
        this.privateKey = KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(d, curve));
    }

    @Override
    public boolean send(PushSubscription subscription) {
        try {
            URI endpoint = URI.create(subscription.getEndpoint());
            String audience = endpoint.getScheme() + "://" + endpoint.getHost();
            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(10))
                    .header("TTL", "86400")
                    .header("Urgency", "normal")
                    .header("Authorization", "vapid t=" + jwt(audience) + ", k=" + publicKey)
                    .POST(HttpRequest.BodyPublishers.noBody())
                    .build();
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status == 404 || status == 410) {
                return false;
            }
            if (status >= 300) {
                log.warn("Push to user {} failed with HTTP {}", subscription.getUserId(), status);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("Push to user {} failed: {}", subscription.getUserId(), e.getMessage());
        }
        return true;
    }

    @Override
    public String publicKey() {
        return publicKey;
    }

    private String jwt(String audience) throws Exception {
        String header = B64.encodeToString("{\"typ\":\"JWT\",\"alg\":\"ES256\"}".getBytes(StandardCharsets.UTF_8));
        long exp = Instant.now().plus(Duration.ofHours(12)).getEpochSecond();
        String claims = B64.encodeToString(("{\"aud\":\"" + audience + "\",\"exp\":" + exp + ",\"sub\":\""
                + subject + "\"}").getBytes(StandardCharsets.UTF_8));
        Signature signer = Signature.getInstance("SHA256withECDSAinP1363Format");
        signer.initSign(privateKey);
        signer.update((header + "." + claims).getBytes(StandardCharsets.US_ASCII));
        return header + "." + claims + "." + B64.encodeToString(signer.sign());
    }
}
