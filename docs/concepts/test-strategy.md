# What proves that the last item cannot be sold twice?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

An arithmetic unit test can check money rules. Lock contention needs simultaneous calls against a database. Browser tests cover yet another boundary.

```mermaid
flowchart TD
    A["Concurrent requests"] --> B["Check inventory invariant"]
    B --> C["Separate browser verification"]
```

## How it works

[InventoryServiceIntegrationTest.java · L239–251](../../services/inventory-service/src/test/java/com/apirat/shop/inventory/InventoryServiceIntegrationTest.java#L239-L251)

```java
void concurrentCheckoutsNeverOversellOrDeadlock() throws Exception {
    Variant first = stockedVariant(5);
    Variant second = stockedVariant(5);
    List<UUID> checkouts =
            IntStream.range(0, 20).mapToObj(i -> UUID.randomUUID()).toList();
    try (var executor = Executors.newFixedThreadPool(8)) {
        List<Callable<Void>> tasks = IntStream.range(0, 20)
                .<Callable<Void>>mapToObj(i -> () -> {
                    // Opposite line order would deadlock without a fixed locking order
                    List<Item> items = i % 2 == 0
                            ? List.of(new Item(first.id(), 1, null), new Item(second.id(), 1, null))
                            : List.of(new Item(second.id(), 1, null), new Item(first.id(), 1, null));
                    reserveStock.onCheckoutStatusChanged(
```

The integration test drives competing reservations. CI separately validates Prometheus fixtures and starts a seeded shop for Playwright. Backend verification also includes ArchUnit and contract tests.

[ci.yml · L155–175](../../.github/workflows/ci.yml#L155-L175)

```yaml
- name: Test the alert rules
  run: >-
    docker run --rm -v "$PWD/docker/prometheus:/rules:ro" --entrypoint promtool prom/prometheus:v3.2.1
    test rules /rules/alerts.test.yml /rules/slo.test.yml

- name: Check who hears about an alert, and that the runbook knows every one
  run: |
    docker run --rm -v "$PWD/docker/prometheus:/rules:ro" --entrypoint amtool prom/alertmanager:v0.28.1 check-config /rules/alertmanager.yml
    node scripts/check-runbook.mjs

- name: Start the full stack
  run: docker compose --profile app up -d --build --wait --wait-timeout 300

- name: Add the demo data
  run: node scripts/seed-demo.mjs

- name: Run end-to-end tests
  working-directory: frontend
  env:
    E2E_BASE_URL: http://localhost:4200
  run: npm run e2e
```

## Failure and limits

A successful integration test covers its specific race. A frontend unit suite cannot establish Keycloak login or real message delivery. E2E changes demo data.

## How to check

From the root use the Maven verify and frontend test commands in README. Read the assertions after both competing tasks finish. Check the review log for suites actually run.

Related · [Does a passing pull request deploy the shop?](pipeline.md)

---

Previous · [Will a renamed response field break the storefront build?](api-contracts.md) · Next · [Would a wrong rounding rule be noticed?](mutation-tests.md)
