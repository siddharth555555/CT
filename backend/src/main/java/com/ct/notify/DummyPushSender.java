package com.ct.notify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Local and test default: logs instead of pushing. Alerts still show in the bell. */
@Component
@ConditionalOnProperty(name = "app.push.provider", havingValue = "dummy", matchIfMissing = true)
public class DummyPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(DummyPushSender.class);

    @Override
    public boolean send(PushSubscription subscription) {
        log.info("Push (dummy) to user {}", subscription.getUserId());
        return true;
    }

    @Override
    public String publicKey() {
        return null;
    }
}
