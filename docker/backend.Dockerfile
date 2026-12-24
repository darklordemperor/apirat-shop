FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY shared-contracts shared-contracts
COPY log-export log-export
COPY service-support service-support
COPY services services

# Builds every module without knowing the service, so all images share this one layer
RUN chmod +x mvnw && ./mvnw -B -T 1C -DskipTests package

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
