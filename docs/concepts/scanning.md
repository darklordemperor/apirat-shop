# Which findings stop the security workflow?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

A new vulnerability can appear without a code change. A separate workflow builds images and checks packages and containers with Trivy. The same workflow looks for passwords and keys that were written into a file.

```mermaid
flowchart TD
    A["Build selected images"] --> B["Scan packages and images"]
    B --> C["Fail on matching findings"]
```

## How it works

[security.yml · L31–45](../../.github/workflows/security.yml#L31-L45)

```yaml
# A secret that was pushed counts as known to everybody: replace it, deleting the line is not enough
- name: Look for secrets in the files
  run: node scripts/scan.mjs secrets

- name: Build the images
  if: success() || failure()
  run: docker compose --profile app --profile backup build

# Fails only for serious vulnerabilities that a newer version fixes. Exceptions: .trivyignore
- name: Scan the libraries of the frontend
  run: node scripts/scan.mjs packages

- name: Scan the images
  if: success() || failure()
  run: node scripts/scan.mjs images
```

The vulnerability scan targets high and critical vulnerabilities with fixes, applies the repository ignore file and returns a failing exit status for matches. The schedule also runs weekly on Monday.

[scan.mjs · L41–49](../../scripts/scan.mjs#L41-L49)

```javascript
const VULNERABILITIES = ['--scanners', 'vuln', '--severity', 'HIGH,CRITICAL', '--ignore-unfixed'];
/** Asks no Maven repository about the projects, which has nothing to do with secrets. */
const SECRETS = [
  '--scanners',
  'secret',
  '--offline-scan',
  '--secret-config',
  '/scan/docker/trivy-secret.yaml',
];
```

The search for secrets covers every file that Git holds or would take in, tests and documents included ([trivy-secret.yaml](../../docker/trivy-secret.yaml)). It leaves out `.env` and the backups, which are secret and ignored by Git.

The website itself is looked at in the main workflow, after the browser tests: ZAP visits the pages of the running shop and reports missing headers, unsafe cookies and the like. What it may find is listed with a reason in [rules.tsv](../../docker/zap/rules.tsv); everything else fails. It sends no attacks, so it says nothing about injections or missing permission checks.

## Failure and limits

Trivy knows the shape of keys and tokens, not of an ordinary password, and it reads the current files, not the history. Unfixed or ignored findings can remain on a successful run. Dependency update proposals require review. CI configuration alone provides no evidence of a clean image today.

## How to check

Compare security.yml triggers with .github/dependabot.yml and inspect .trivyignore. Check which image list scanImages obtains from Compose.

Related · [What runs inside a deployed web or service container?](containers.md)

---

Previous · [Does a passing pull request deploy the shop?](pipeline.md) · Next · [What does the published latency number measure?](load-tests.md)
