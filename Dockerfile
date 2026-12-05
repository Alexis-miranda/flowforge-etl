# syntax=docker/dockerfile:1
#
# Builds both Spring Boot executables in one Maven run and produces two images:
#   docker build --target api    -t flowforge-api .
#   docker build --target worker -t flowforge-worker .
# deploy/docker-compose.yml does this for you.

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY . .
# The cache mount keeps ~/.m2 between builds without baking it into a layer.
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -DskipTests -pl flowforge-api,flowforge-worker -am package

FROM eclipse-temurin:21-jre-alpine AS runtime
# Unprivileged user; /data is where uploads and FRONT outputs live (a shared volume
# between the API and the worker, which must see the same paths).
RUN addgroup -S flowforge && adduser -S -G flowforge flowforge \
    && mkdir -p /data/uploads /data/output /app \
    && chown -R flowforge:flowforge /data
ENV FLOWFORGE_UPLOAD_DIR=/data/uploads \
    FLOWFORGE_OUTPUT_DIR=/data/output \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
WORKDIR /app
USER flowforge

FROM runtime AS api
COPY --from=build /src/flowforge-api/target/flowforge-api-*.jar /app/app.jar
# Inside a container the API must listen on all interfaces; only the reverse proxy
# publishes a port to the outside.
ENV FLOWFORGE_API_HOST=0.0.0.0 FLOWFORGE_API_PORT=8080
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=5 \
    CMD wget -q -O /dev/null http://127.0.0.1:8080/actuator/health || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]

FROM runtime AS worker
COPY --from=build /src/flowforge-worker/target/flowforge-worker-*.jar /app/app.jar
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
