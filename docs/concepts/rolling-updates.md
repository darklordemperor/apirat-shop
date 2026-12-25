# What happens if a replacement never becomes healthy?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

The update script starts an additional instance while an old one continues serving. Only a successful readiness wait permits removal of the old instance.

```mermaid
flowchart TD
    A["Start extra instance"] --> B["Wait for health"]
    B --> C["Retire old only on success"]
```

## How it works

[update.mjs · L64–71](../../scripts/update.mjs#L64-L71)

```javascript
async function replace(service, old) {
  const before = new Set((await containersOf(service)).map(({ Id }) => Id));
  try {
    await compose(
      ...['up', '-d', '--no-deps', '--no-build', '--no-recreate'],
      ...['--scale', `${service}=${before.size + 1}`],
      ...['--wait', '--wait-timeout', String(HEALTHY_SECONDS), service],
    );
```

The script remembers existing IDs, increases the scale and waits up to 180 seconds. On failure it targets new containers for cleanup. On success it allows discovery time before stopping the old one.

[update.mjs · L72–83](../../scripts/update.mjs#L72-L83)

```javascript
} catch (error) {
  for (const { Id } of await containersOf(service)) {
    if (!before.has(Id)) {
      console.error(await docker('logs', '--tail', '30', Id));
      await docker('rm', '-f', Id);
    }
  }
  throw new Error(`${service} did not become healthy, the old one goes on. ${error.message}`);
}
await new Promise((resolve) => setTimeout(resolve, FOUND_BY_ALL_MS));
await docker('stop', '-t', String(FINISH_SECONDS), old.Id);
await docker('rm', old.Id);
```

## Failure and limits

This requires spare capacity and compatible migrations across versions. It cannot reverse a database change already applied. Fixed development names and ports prevent this procedure.

## How to check

Read replace and compare the HA override with base Compose. Follow the catch branch to verify which IDs survive. Do not start an update to test documentation.

Related · [Does a successful database dump include pictures?](backup.md)

---

Previous · [How do shop and login traffic reach different servers?](public-edge.md) · Next · [Can the shop keep taking orders after one container dies?](high-availability.md)
