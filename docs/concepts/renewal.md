# What if a member cannot afford automatic renewal?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A member opts into wallet renewal. The service warns them before a charge and checks that the notice still describes the current term.

```mermaid
flowchart TD
    A["Opt in and notify"] --> B["Scheduled wallet attempt"]
    B --> C["Renew or retry within grace"]
```

## How it works

[SubscriptionRenewal.java · L15–19](../../services/user-service/src/main/java/com/apirat/shop/user/domain/model/SubscriptionRenewal.java#L15-L19)

```java
private static final Duration NOTICE_BEFORE_END = Duration.ofDays(7);
private static final Duration CHARGE_BEFORE_END = Duration.ofDays(3);
private static final Duration NOTICE_TIME = Duration.ofDays(1);
private static final Duration RETRY_AFTER = Duration.ofDays(1);
private static final Duration GIVE_UP_AFTER_END = Duration.ofDays(2);
```

The notice window starts seven days before expiry. The normal charge is three days before expiry with at least one day of notice. A changed term or tier needs another notice.

[SubscriptionRenewal.java · L34–45](../../services/user-service/src/main/java/com/apirat/shop/user/domain/model/SubscriptionRenewal.java#L34-L45)

```java
    if (now.isAfter(last.endsAt().plus(GIVE_UP_AFTER_END))) {
        return Step.GIVE_UP;
    }
    if (!hasToldAbout(last)) {
        return now.isBefore(last.endsAt().minus(NOTICE_BEFORE_END)) ? Step.WAIT : Step.TELL;
    }
    return now.isBefore(notice.nextAttemptAt()) ? Step.WAIT : Step.CHARGE;
}

/** Another term or an upgrade since then costs something else, so the customer has to be told again. */
public boolean hasToldAbout(SubscriptionTerm last) {
    return notice != null && notice.termId().equals(last.id()) && notice.tier() == last.tier();
```

## Failure and limits

An unsuccessful wallet attempt can retry daily until the two-day grace window ends. A scheduled retry cannot guarantee uninterrupted benefits.

## How to check

Read [SubscriptionRenewalTest](../../services/user-service/src/test/java/com/apirat/shop/user/domain/model/SubscriptionRenewalTest.java) and noticeAt. Compare the usual charge date with a late notice and check GIVE_UP after the grace period.

Related · [Why does the sales dashboard differ from wallet deposits?](sales.md)

---

Previous · [Why does upgrading cost less than a full term?](membership.md) · Next · [Why can one shop appear twice on a receipt?](schema-history.md)
