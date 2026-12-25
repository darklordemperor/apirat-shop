# Which dependency findings stop the security workflow?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

A new vulnerability can appear without a code change. A separate workflow builds images and checks packages and containers with Trivy.

```mermaid
flowchart TD
    A["Build selected images"] --> B["Scan packages and images"]
    B --> C["Fail on matching findings"]
```

## How it works

[security.yml · L31–40](../../.github/workflows/security.yml#L31-L40)

```yaml
- name: Build the images
  run: docker compose --profile app --profile backup build

# Fails only for serious vulnerabilities that a newer version fixes. Exceptions: .trivyignore
- name: Scan the libraries of the frontend
  run: node scripts/scan.mjs packages

- name: Scan the images
  if: success() || failure()
  run: node scripts/scan.mjs images
```

The scan targets high and critical vulnerabilities with fixes, applies the repository ignore file and returns a failing exit status for matches. The schedule also runs weekly on Monday.

[scan.mjs · L42–52](../../scripts/scan.mjs#L42-L52)

```javascript
TRIVY,
kind,
'--scanners',
'vuln',
'--severity',
'HIGH,CRITICAL',
'--ignore-unfixed',
'--ignorefile',
'/.trivyignore',
'--exit-code',
'1',
```

## Failure and limits

Unfixed or ignored findings can remain on a successful run. Dependency update proposals require review. CI configuration alone provides no evidence of a clean image today.

## How to check

Compare security.yml triggers with .github/dependabot.yml and inspect .trivyignore. Check which image list scanImages obtains from Compose.

Related · [What runs inside a deployed web or service container?](containers.md)

---

Previous · [Does a passing pull request deploy the shop?](pipeline.md) · Next · [What does the published latency number measure?](load-tests.md)
