# What does the published latency number measure?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

A shopper waits first for the page and later for a payable order. The k6 scenario measures these waits separately so quick HTML cannot hide a stalled reservation.

```mermaid
flowchart TD
    A["Browse or buy"] --> B["Measure each stage"]
    B --> C["Evaluate separate percentiles"]
```

## How it works

[shop.js · L62–70](../../load-test/shop.js#L62-L70)

```javascript
thresholds: {
  checks: ['rate>0.99'],
  http_req_failed: ['rate<0.01'],
  'http_req_duration{kind:page}': ['p(95)<800'],
  'http_req_duration{kind:api}': ['p(95)<500'],
  // Kafka and the outbox (polled every second) are in between
  order_ready_to_pay: ['p(95)<6000'],
  order_paid: ['p(95)<6000'],
},
```

The thresholds require fewer than one percent failed HTTP requests. Page and API p95 limits are 800 and 500 milliseconds. Readiness and paid p95 each have six seconds.

[shop.js · L113–121](../../load-test/shop.js#L113-L121)

```javascript
export function buy({ variants }, username = __ENV.USERNAME, number = Number(__ENV.NUMBER)) {
  if (!signedIn) {
    signIn(username);
    signedIn = true;
  }
  const variantId = variants[number % variants.length];
  send('POST', '/api/v1/wallet/top-ups', { amount: 5000, outcome: 'SUCCESS' });
  send('POST', '/api/v1/cart/items', { variantId, quantity: 1 });
  const { grandTotal } = send('POST', '/api/v1/checkout/preview', {
```

## Failure and limits

The purchase scenario leaves cancellation history. Prior machine measurements are historical and depend on data size, warm caches and competing work.

## How to check

Inspect the scenario executors and waitFor in load-test/shop.js. Compare the thresholds with limit.js before interpreting results. Never target a shared shop for this check.

Related · [How do shop and login traffic reach different servers?](public-edge.md)

---

Previous · [Which dependency findings stop the security workflow?](scanning.md) · Next · [What runs inside a deployed web or service container?](containers.md)
