# Stage 1: build Spring Boot JAR with Maven
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml ./
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B package -DskipTests

# Stage 2: run on slim JRE Alpine runtime as a non-root user
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S krikbuzz && adduser -S -G krikbuzz krikbuzz
WORKDIR /app
COPY --chown=krikbuzz:krikbuzz --from=build /app/target/krikbuzz-live-*.jar ./app.jar
USER krikbuzz
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=25s --retries=6 \
  CMD wget -qO- "http://127.0.0.1:${PORT:-8080}/api/health" | grep -q '"ok"' || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
