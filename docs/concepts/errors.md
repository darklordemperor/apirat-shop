# How does an API conflict become a readable message?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Delivery and diagnosis

When checkout prices change, the browser needs an actionable explanation in the selected language. A problem response carries a stable type code.

```mermaid
flowchart TD
    A["Domain conflict"] --> B["Problem type"]
    B --> C["Localized guidance"]
```

## How it works

[ProblemDetailSupport.java · L74–84](../../service-support/src/main/java/com/apirat/shop/support/web/ProblemDetailSupport.java#L74-L84)

```java
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setTitle(title);
    problem.setType(typeOf(type));
    attachTracing(problem, request);
    return problem;
}

/** The last part is the code by which the frontend finds its own text (problem.ts). */
static URI typeOf(String code) {
    return URI.create("https://apirat.local/errors/" + code);
}
```

The service puts the business code at the end of a type URI. Angular first checks that code, then validation fields, then HTTP status. Request IDs can connect the failure to logs.

[problem.ts · L179–188](../../frontend/src/app/core/api/problem.ts#L179-L188)

```typescript
const problem = error.error as ProblemDetail | null;
const byCode = BY_CODE[problem?.type?.split('/').at(-1) ?? ''];
if (byCode) {
  return byCode;
}
const fields = Object.keys(problem?.errors ?? {}).map(fieldName);
if (fields.length > 0) {
  return $localize`กรุณาตรวจสอบ: ${[...new Set(fields)].join(', ')}`;
}
return BY_STATUS[error.status] ?? $localize`คำขอไม่สำเร็จ (${error.status})`;
```

## Failure and limits

Unknown failures can show a generic message. Check the response status and request identifier without sharing personal fields. A conflict generally needs refreshed input.

## How to check

Search both sides for price-changed. Compare the exception handler’s conflict status with the code table and the fallback branch.

Related · [Can someone opt out after an email was queued?](order-email.md)

---

Previous · [Can a closed tab still show a message?](web-push.md) · Next · [Will the gateway repeat a failed purchase?](circuit-breakers.md)
