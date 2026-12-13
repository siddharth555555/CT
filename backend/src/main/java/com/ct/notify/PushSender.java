package com.ct.notify;

/**
 * Wakes a browser so it shows the user's newest alert. One bean, picked by {@code app.push.provider}.
 * Sends no content: the service worker fetches the alert itself, so nothing private passes the push service.
 */
public interface PushSender {

    /** @return false if the push service says this browser is gone (the subscription should be dropped) */
    boolean send(PushSubscription subscription);

    /** The public key browsers need to subscribe, or null when push is off. */
    String publicKey();
}
