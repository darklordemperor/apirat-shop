# What runs inside a deployed web or service container?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

The frontend builds localized assets against OpenAPI. The Java services package their own executable jars. Both images separate the build tools from application startup.

```mermaid
flowchart TD
    A["Build workspaces"] --> B["Copy runtime artifacts"]
    B --> C["Start profile services"]
```

## How it works

[frontend.Dockerfile · L1–9](../../docker/frontend.Dockerfile#L1-L9)

```dockerfile
FROM node:24-alpine AS build
WORKDIR /app
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
COPY openapi/ /openapi/
RUN npm run build

FROM node:24-alpine
```

Node 24 builds the site. The backend runtime copies the selected jar, sets a 512 MB heap cap and runs as a dedicated user. Compose chooses host mappings and service names.

[backend.Dockerfile · L24–33](../../docker/backend.Dockerfile#L24-L33)

```dockerfile
ARG SERVICE_MODULE
ENV JAVA_TOOL_OPTIONS="-Xmx512m"
# compose.yaml decides which ports of the container the host can reach
ENV SERVER_ADDRESS=0.0.0.0
COPY --from=build /workspace/${SERVICE_MODULE}/target/*.jar /app/app.jar
RUN addgroup -S app && adduser -S app -G app
USER app
EXPOSE 8080
# A service that starts again has another address, and Java would use the old one for 30 seconds
ENTRYPOINT ["java", "-Dsun.net.inetaddr.ttl=2", "-jar", "/app/app.jar"]
```

## Failure and limits

A host loopback address means the current container inside Docker. Inspect environment overrides when a local service works but its container cannot reach a dependency.

## How to check

From the root run docker compose --profile app config --quiet. Compare the service hostnames with the host ports in README. Validation does not start a container.

Related · [Which dependency findings stop the security workflow?](scanning.md)

---

Previous · [What does the published latency number measure?](load-tests.md) · Next · [How do shop and login traffic reach different servers?](public-edge.md)
