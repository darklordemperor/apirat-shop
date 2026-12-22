FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace
ARG SERVICE_MODULE

COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY shared-contracts shared-contracts
COPY services services

RUN chmod +x mvnw && ./mvnw -B -DskipTests package -pl "${SERVICE_MODULE}" -am

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
ARG SERVICE_MODULE
ENV JAVA_TOOL_OPTIONS="-Xmx512m"
COPY --from=build /workspace/${SERVICE_MODULE}/target/*.jar /app/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
