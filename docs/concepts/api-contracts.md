# Will a renamed response field break the storefront build?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

Five OpenAPI files describe the service endpoints. The frontend compares generated service shapes with its own models before shipping.

```mermaid
flowchart TD
    A["Service OpenAPI"] --> B["Schema freshness check"]
    B --> C["Compile model comparisons"]
```

## How it works

[api-types.mjs · L108–116](../../frontend/api-types.mjs#L108-L116)

```javascript
if (process.argv.includes('--check')) {
  const problems = unknownAddresses(paths).map((address) => `No service answers ${address}`);
  if (readFileSync(FILE, 'utf8').replaceAll('\r\n', '\n') !== text) {
    problems.push('api.schema.ts is not up to date: run npm run api-types');
  }
  if (problems.length > 0) {
    console.error(problems.join('\n'));
    process.exit(1);
  }
```

Check mode catches missing addresses and a stale generated schema. TypeScript compares nested fields in both directions after removing null and undefined.

[api.check.ts · L18–27](../../frontend/src/app/core/api/api.check.ts#L18-L27)

```typescript
type Known<T> = Exclude<T, null | undefined>;
type Same<A, B> = [A] extends [B] ? ([B] extends [A] ? true : false) : false;

/** The fields that differ, such as "items.status". Never when there are none. */
export type Differences<Website, Service, Path extends string = ''> = [Known<Website>] extends [
  readonly (infer A)[],
]
  ? [Known<Service>] extends [readonly (infer B)[]]
    ? Differences<A, B, Path>
    : Path
```

## Failure and limits

The hand-written model remains responsible for nullability. A matching shape cannot prove prices, permissions or availability at runtime.

## How to check

Run node api-types.mjs --check from frontend, then npm.cmd run build. The check path should leave the generated schema unchanged. Compare ApiDescriptionTest in the owning module.

Related · [Would a wrong rounding rule be noticed?](mutation-tests.md)

---

Previous · [Where should an operator look when orders stop moving?](incident-triage.md) · Next · [What proves that the last item cannot be sold twice?](test-strategy.md)
