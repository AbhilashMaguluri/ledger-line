# Multi-stage Docker build for LedgerLine backend
# Stage 1: Build the Spring Boot application jar
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /workspace

# Copy build descriptor and wrapper
COPY mvnw .
COPY .mvn .mvn
COPY pom.xml .

# Download dependencies offline (cached layer)
RUN sed -i 's/\r$//' mvnw && chmod +x ./mvnw && ./mvnw dependency:go-offline -B || true

# Copy application source and build production artifact
COPY src src
RUN ./mvnw clean package -DskipTests

# Stage 2: Minimal hardened runtime image
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# Non-root user for principle of least privilege
RUN addgroup -S ledgergroup && adduser -S ledgeruser -G ledgergroup

# Copy built artifact from builder stage
COPY --from=builder /workspace/target/*.jar app.jar
RUN chown -R ledgeruser:ledgergroup /app

USER ledgeruser

ENV PORT=8080
EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=30s --retries=3 \
  CMD wget -q --spider http://localhost:${PORT:-8080}/actuator/health/liveness || exit 1

ENTRYPOINT ["java", "-jar", "app.jar"]

