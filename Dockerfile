# syntax=docker/dockerfile:1
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY . .
ARG MODULE=philosopher-service
RUN --mount=type=cache,target=/root/.m2,sharing=locked mvn -B -pl ${MODULE} -am package -DskipTests

FROM eclipse-temurin:17-jre-jammy
ARG MODULE=philosopher-service
RUN groupadd --gid 10001 app && useradd --uid 10001 --gid 10001 --home-dir /app --no-create-home app
RUN mkdir -p /state && chown app:app /state
WORKDIR /app
COPY --from=build /workspace/${MODULE}/target/${MODULE}-1.0.0.jar /app/app.jar
COPY --chmod=755 docker/healthcheck.sh /app/healthcheck.sh
USER app
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 CMD ["/app/healthcheck.sh"]
ENV SERVER_PORT=8080
ENTRYPOINT ["java","-XX:MaxRAMPercentage=70","-jar","/app/app.jar"]
