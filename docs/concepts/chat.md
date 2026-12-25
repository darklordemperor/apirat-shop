# Does reporting a conversation reveal later messages?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A buyer reports a private conversation. The report stores a message boundary so review can be limited to the relevant history.

```mermaid
flowchart TD
    A["Reported conversation"] --> B["Clamp message cursor"]
    B --> C["Read bounded history"]
```

## How it works

[ChatUseCase.java · L236–243](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ChatUseCase.java#L236-L243)

```java
if (conversation.closed()) {
    throw new BusinessConflictException("chat-closed", "An admin closed the conversation");
}
long unread = conversations.countUnread(conversation, fromShop);
if (unread >= MAX_UNREAD) {
    throw new BusinessConflictException("chat-unread", "The other side has to read first");
}
return unread;
```

Chat rejects closed threads and limits unread messages to 30. A report read caps its cursor at the reported message and checks picture membership against the same boundary.

[ReportChatUseCase.java · L69–80](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ReportChatUseCase.java#L69-L80)

```java
/** The newest messages before the one with the id {@code before}, or the last ones when it is null. */
public List<ChatMessage> read(UUID reportId, Long before) {
    ChatReport report = require(reportId);
    long end = report.untilMessageId() + 1;
    return conversations.findBefore(
            report.conversationId(), before == null ? end : Math.min(before, end), MESSAGES_AT_ONCE);
}

public PictureFile picture(UUID reportId, UUID pictureId) {
    ChatReport report = require(reportId);
    if (!conversations.hasPicture(report.conversationId(), pictureId, report.untilMessageId())) {
        throw new ResourceNotFoundException("Picture not found");
```

## Failure and limits

A new message after the report should be outside the result. A picture ID alone cannot establish access. A sender at the cap must wait for a read.

## How to check

Trace a before cursor greater than the report boundary through Math.min. Check how an unrelated picture reaches the missing-resource branch.

Related · [Why is the total visible while confirmation is disabled?](preview.md)

---

Previous · [What happens after a customer flags a listing?](content-reports.md) · Next · [Does saving an item hold it for me?](cart.md)
