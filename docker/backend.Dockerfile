FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY shared-contracts shared-contracts
COPY log-export log-export
COPY service-support service-support
COPY services services

# Builds every module without knowing the service, so all images share this one layer. Maven Central sometimes refuses
# downloads for a while (429); only then it waits and goes on with what is still missing.
RUN set -o pipefail; chmod +x mvnw; \
    for pause in 15 45 90 stop; do \
        ./mvnw -B -T 1C -DskipTests package 2>&1 | tee /tmp/build.log && exit 0; \
        [ "$pause" != stop ] && grep -qE "Failed to fetch|Could not transfer" /tmp/build.log || exit 1; \
        echo "A download failed, trying again in $pause seconds"; sleep "$pause"; \
    done

FROM eclipse-temurin:21-jre-alpine
# Fixes that are newer than the base image
RUN apk upgrade --no-cache
WORKDIR /app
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
