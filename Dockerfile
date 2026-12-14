# One Dockerfile for every service in the multi-module build.
# Usage: docker build --build-arg SERVICE=catalog-service .

FROM eclipse-temurin:21-jdk AS build
ARG SERVICE
WORKDIR /workspace

COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY common-events common-events
COPY catalog-service catalog-service
COPY booking-service booking-service
COPY payment-service payment-service
COPY notification-service notification-service

RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -q -B -pl ${SERVICE} -am package -DskipTests \
 && cp ${SERVICE}/target/${SERVICE}-*.jar /workspace/app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
