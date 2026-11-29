# ---------- Этап 1: сборка ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build

# Сначала только pom.xml: слой с зависимостями кэшируется и не пересобирается при правке кода
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q package -DskipTests

# ---------- Этап 2: запуск ----------
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

# Отдельный пользователь без прав root
RUN addgroup -S stockflow && adduser -S stockflow -G stockflow

COPY --from=build --chown=stockflow:stockflow /build/target/*.jar /app/app.jar

USER stockflow
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
  CMD wget -qO /dev/null http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]