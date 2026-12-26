# Stage 1: build frontend
FROM node:22-alpine AS frontend-build
WORKDIR /app/frontend
COPY frontend/package*.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# Stage 2: build backend (with frontend static bundle embedded)
FROM maven:3.9-eclipse-temurin-21 AS backend-build
WORKDIR /app/backend
COPY backend/pom.xml ./
COPY backend/src ./src
RUN mkdir -p ./src/main/resources/static
COPY --from=frontend-build /app/frontend/dist ./src/main/resources/static
RUN --mount=type=cache,target=/root/.m2 mvn package -DskipTests -B

# Stage 3: single-container runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=backend-build /app/backend/target/krikbuzz-live-*.jar ./app.jar
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=20s --retries=5 \
  CMD wget -qO- http://localhost:8080/api/health | grep -q '"ok"' || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
