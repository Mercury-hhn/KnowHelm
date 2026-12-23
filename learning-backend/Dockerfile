FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml ./
COPY src ./src
# Runtime integration tests require an isolated database and run separately.
RUN mvn -B -DskipTests package

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
RUN command -v wget \
    && addgroup -S learning && adduser -S learning -G learning \
    && mkdir -p /data/uploads /app/logs \
    && chown learning:learning /data/uploads /app/logs
COPY --from=build /build/target/learning-backend-0.0.1-SNAPSHOT.jar /app/app.jar
USER learning
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=5s --start-period=40s --retries=12 \
    CMD wget -qO- http://127.0.0.1:8080/actuator/health > /dev/null || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
