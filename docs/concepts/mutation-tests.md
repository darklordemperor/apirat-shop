# Would a wrong rounding rule be noticed?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

Executing a line is weaker evidence than detecting a faulty calculation. PIT changes selected compiled behavior and checks whether a test catches it.

```mermaid
flowchart TD
    A["Selected domain code"] --> B["Run tests against mutations"]
    B --> C["Compare mutation score"]
```

## How it works

[pom.xml · L223–234](../../pom.xml#L223-L234)

```xml
<targetClasses>
    <param>com.apirat.shop.order.domain.model.*</param>
    <param>com.apirat.shop.user.domain.model.Subscription*</param>
</targetClasses>
<targetTests>
    <param>com.apirat.shop.*.domain.model.*</param>
</targetTests>
<threads>4</threads>
<timestampedReports>false</timestampedReports>
<parseSurefireArgLine>false</parseSurefireArgLine>
<failWhenNoMutations>false</failWhenNoMutations>
<mutationThreshold>90</mutationThreshold>
```

The mutation profile targets order domain models and subscription classes. CI runs test-compile with that profile after ordinary verification. The configured threshold is 90 percent.

[ci.yml · L42–47](../../.github/workflows/ci.yml#L42-L47)

```yaml
    JAVA_TOOL_OPTIONS: "-Xmx512m"
  run: ./mvnw -B verify

# Changes the code about money in small ways. Fails when the tests notice fewer than 90% of them
- name: Test the tests of the money code
  run: ./mvnw -B -Pmutation -pl services/order-service,services/user-service -am test-compile
```

## Failure and limits

Surviving mutants need inspection. An empty target can pass because failWhenNoMutations is false. This threshold says nothing about gateway or frontend coverage.

## How to check

Use the README mutation command and open each target module’s PIT report. Check the number of generated mutants before trusting a percentage.

Related · [Will a renamed response field break the storefront build?](api-contracts.md)

---

Previous · [What proves that the last item cannot be sold twice?](test-strategy.md) · Next · [Does a passing pull request deploy the shop?](pipeline.md)
