# ── Stage 1: Build ───────────────────────────────────────────────────────────
FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /build

# Copy pom first so dependency resolution is cached as its own layer.
# Re-downloads only when pom.xml changes.
COPY pom.xml .
RUN mvn dependency:go-offline -q

COPY src ./src
RUN mvn package -DskipTests -q

# ── Stage 2: Runtime ──────────────────────────────────────────────────────────
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

COPY --from=builder /build/target/posts-publisher-1.0.0.jar app.jar

# Content files are mounted at runtime via Docker volume — not baked in.
RUN mkdir -p /data/posts

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
