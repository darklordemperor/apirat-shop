# Can someone opt out after an email was queued?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Delivery and diagnosis

The shop queues order mail so an SMTP outage need not stop the original order. Preferences can change before the worker sends it.

```mermaid
flowchart TD
    A["Queue order mail"] --> B["Recheck preferences"]
    B --> C["Send or remove"]
```

## How it works

[OrderEmailUseCase.java · L60–72](../../services/user-service/src/main/java/com/apirat/shop/user/application/usecase/OrderEmailUseCase.java#L60-L72)

```java
void onOrderChanged(OrderChangedEvent event) {
    kindOf(event.change())
            .ifPresent(kind -> queue.add(new OrderEmail(
                    UUID.randomUUID(),
                    event.customerKeycloakSub(),
                    kind,
                    event.orderId(),
                    event.shopName(),
                    event.items().getFirst().productName(),
                    event.items().size() - 1,
                    event.amount(),
                    0,
                    Instant.now(clock))));
```

The job locks due work, resolves the current recipient and checks the latest language and preference. Missing or opted-out recipients leave the queue without sending.

[OrderEmailUseCase.java · L81–101](../../services/user-service/src/main/java/com/apirat/shop/user/application/usecase/OrderEmailUseCase.java#L81-L101)

```java
    return false;
}
OrderEmail email = next.get();
Optional<UserAccount> recipient = users.findByKeycloakSub(email.recipientKeycloakSub())
        .filter(user -> !user.email().isBlank());
// Asked now and not when it was queued: somebody who switched it off wants no more
MessageSettings settings =
        recipient.map(user -> users.findMessageSettings(user.id())).orElse(null);
if (settings == null || !settings.orderEmails()) {
    queue.remove(email.id());
    return true;
}
try {
    mailer.send(
            recipient.get().email(),
            text.subject(email, settings.language()),
            text.body(email, settings.language()));
    queue.remove(email.id());
    return true;
} catch (MailNotSentException ex) {
    retryLater(email, now, ex);
```

## Failure and limits

A mail failure schedules another attempt with a one-hour maximum wait and a one-day give-up rule. SMTP acceptance and database removal are separate effects, so duplicate delivery is possible.

## How to check

Read retryLater and the mail settings tests. On a disposable local stack use Mailpit for delivery evidence. An empty inbox alone cannot prove a failed order.

Related · [How does an API conflict become a readable message?](errors.md)

---

Previous · [How long does order news stay visible?](inbox.md) · Next · [Can a closed tab still show a message?](web-push.md)
