# SmartBuy AI Multi-stage Production Dockerfile
# Stage 1: Build with official Maven + Eclipse Temurin Java 21
FROM maven:3.9-eclipse-temurin-21-alpine AS builder
WORKDIR /workspace

COPY pom.xml .
COPY src src
RUN mvn -B clean package -DskipTests

# Stage 2: Minimal Non-Root Java 21 JRE Runtime (with latest Alpine security patches)
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN apk update && apk upgrade --no-cache && \
    addgroup -S smartbuy && adduser -S smartbuy -G smartbuy && \
    mkdir -p /app/uploads/products && chown -R smartbuy:smartbuy /app/uploads

COPY --from=builder /workspace/target/smartbuy-backend-*.jar app.jar
RUN chown smartbuy:smartbuy app.jar

USER smartbuy

ENV PORT=8080 \
    SPRING_PROFILES_ACTIVE=prod

EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=45s --retries=6 \
  CMD wget --quiet --tries=1 --spider http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-XX:+UseG1GC", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
