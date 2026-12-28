# One Dockerfile for every service, so that all images are built the same way.
# Usage: docker build --build-arg SERVICE=catalog-service -t catalog-service .

FROM eclipse-temurin:21-jdk AS dependencies
WORKDIR /workspace

# Only the files that decide which libraries are needed. This stage is the same for every service,
# so the libraries are downloaded once and again only when a pom.xml changes.
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY common-events/pom.xml common-events/
COPY catalog-service/pom.xml catalog-service/
COPY booking-service/pom.xml booking-service/
COPY payment-service/pom.xml payment-service/
COPY notification-service/pom.xml notification-service/
RUN ./mvnw -q -B dependency:go-offline

FROM dependencies AS build
ARG SERVICE
COPY common-events/src common-events/src
COPY ${SERVICE}/src ${SERVICE}/src
RUN ./mvnw -q -B -pl ${SERVICE} -am package -DskipTests \
 && cp ${SERVICE}/target/${SERVICE}-*.jar /workspace/app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --no-create-home app
WORKDIR /app
COPY --from=build /workspace/app.jar app.jar
USER app
ENTRYPOINT ["java", "-jar", "app.jar"]
