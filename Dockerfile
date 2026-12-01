FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q package -DskipTests

 FROM amazoncorretto:17-alpine
 WORKDIR /app

 RUN addgroup -S stockflow && adduser -S stockflow -G stockflow

 COPY --chown=stockflow:stockflow target/stockflow-*.jar /app/app.jar

 USER stockflow
 EXPOSE 8080

 HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
   CMD wget -qO /dev/null http://localhost:8080/actuator/health || exit 1

 ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]