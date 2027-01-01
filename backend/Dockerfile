# syntax=docker/dockerfile:1

# Build stage runs natively on the build host ($BUILDPLATFORM) since the shaded JAR
# is architecture-independent JVM bytecode targeting Java 21.
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS builder

WORKDIR /workspace

# Copy Gradle wrapper & build scripts first for layer caching
COPY gradlew settings.gradle.kts build.gradle.kts gradle.properties ./
COPY gradle ./gradle
COPY shared/build.gradle.kts ./shared/build.gradle.kts
COPY backend/build.gradle.kts ./backend/build.gradle.kts

RUN chmod +x gradlew

# Copy module sources (intentionally omitting :app so no Android SDK is needed)
COPY shared/src ./shared/src
COPY backend/src ./backend/src

RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew :backend:shadowJar --no-daemon -x test -PskipWasm=true

# Runtime stage targets the container architecture (linux/arm64 on Oracle Cloud ARM)
FROM eclipse-temurin:21-jre-alpine AS runtime

RUN addgroup -g 10001 -S app && adduser -u 10001 -S app -G app \
    && mkdir -p /app/data \
    && chown -R app:app /app

WORKDIR /app
COPY --from=builder --chown=app:app /workspace/backend/build/libs/taipeibus-backend-all.jar /app/taipeibus-backend.jar

USER app

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/healthz || exit 1

ENTRYPOINT ["java", \
    "-XX:+UseContainerSupport", \
    "-XX:MaxRAMPercentage=75.0", \
    "-Djava.security.egd=file:/dev/./urandom", \
    "-Dorg.sqlite.tmpdir=/tmp", \
    "-jar", "/app/taipeibus-backend.jar"]
