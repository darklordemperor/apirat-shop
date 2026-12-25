# Does a passing pull request deploy the shop?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

CI checks changes for main. Release work requires separate conditions and access to a configured host.

```mermaid
flowchart TD
    A["Checks for main"] --> B["Push and deployment conditions"]
    B --> C["Configured release workflow"]
```

## How it works

[ci.yml · L172–177](../../.github/workflows/ci.yml#L172-L177)

```yaml
deploy:
  name: Deploy
  needs: [backend, frontend, sonar, e2e]
  if: github.event_name == 'push'
  uses: ./.github/workflows/deploy.yml
  permissions:
```

Backend and frontend checks supply coverage artifacts to the conditional Sonar steps. E2E is a separate dependency. Deployment requires a push path and the host setting on main.

[deploy.yml · L23–31](../../.github/workflows/deploy.yml#L23-L31)

```yaml
jobs:
  images:
    name: Build and publish the images
    if: vars.DEPLOY_HOST != '' && github.ref == 'refs/heads/main'
    runs-on: ubuntu-latest
    timeout-minutes: 30
    permissions:
      contents: read
      packages: write
```

## Failure and limits

With no Sonar token the scanner steps are skipped. A green job can therefore lack a cloud analysis. A missing deploy host leaves no evidence of a live rollout.

## How to check

Read the push and pull request filters and the SONAR_TOKEN conditions. Follow the reusable workflow job dependencies without starting it.

Related · [What proves that the last item cannot be sold twice?](test-strategy.md)

---

Previous · [Would a wrong rounding rule be noticed?](mutation-tests.md) · Next · [Which dependency findings stop the security workflow?](scanning.md)
