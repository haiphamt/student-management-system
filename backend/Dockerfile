# syntax=docker/dockerfile:1
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
COPY src src
RUN --mount=type=cache,target=/root/.m2 mvn -B -ntp package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/sms-be-0.0.1-SNAPSHOT.jar application.jar
USER 10001
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "application.jar"]
