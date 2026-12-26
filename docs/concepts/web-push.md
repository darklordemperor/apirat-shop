# Can a closed tab still show a message?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Delivery and diagnosis

A subscribed browser can receive a push through its vendor. The service worker also gives offline navigations a fallback page.

```mermaid
flowchart TD
    A["Subscribed browser"] --> B["Vendor push service"]
    B --> C["Worker notification"]
```

## How it works

[PushUseCase.java · L78–98](../../services/user-service/src/main/java/com/apirat/shop/user/application/usecase/PushUseCase.java#L78-L98)

```java
PushSubscription browser = push.subscription();
switch (sender.send(browser, PushText.of(push.notification(), browser.language()))) {
    case SENT -> subscriptions.remove(push);
    case SUBSCRIPTION_ENDED -> subscriptions.delete(browser.id());
    case REFUSED -> {
        log.warn(
                "The push service refused notification {}",
                push.notification().id());
        subscriptions.remove(push);
    }
    case TRY_LATER -> {
        if (push.attempts() + 1 >= MAX_ATTEMPTS) {
            log.warn(
                    "Gave up on sending notification {} to a browser",
                    push.notification().id());
            subscriptions.remove(push);
        } else {
            // 1, 4, 16, 64 and 256 minutes
            subscriptions.retryAt(push, now.plus(Duration.ofMinutes(1L << (2 * push.attempts()))));
        }
    }
```

The sender distinguishes successful, ended, refused and transient outcomes. Temporary failures get up to six attempts. The worker turns the payload into a notification with a destination.

[sw.js · L43–54](../../frontend/public/sw.js#L43-L54)

```javascript
self.addEventListener('push', (event) => {
  const { title, body, url, tag, lang } = event.data.json();
  event.waitUntil(
    self.registration.showNotification(title, {
      body,
      tag,
      lang,
      // Also when it replaces an older one
      renotify: true,
      icon: '/icons/icon-192.png',
      badge: '/icons/badge-96.png',
      data: { url },
```

## Failure and limits

An ended subscription is removed. Losing the stored push key requires resubscription. The offline page cannot place orders. Device delivery depends on permissions and vendor access.

## How to check

Inspect the navigation catch in sw.js and the retry schedule in PushUseCase. Reading the worker does not verify an installed phone or vendor delivery.

Related · [Will the gateway repeat a failed purchase?](circuit-breakers.md)

---

Previous · [Can someone opt out after an email was queued?](order-email.md) · Next · [How does an API conflict become a readable message?](errors.md)
