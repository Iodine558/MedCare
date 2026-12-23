FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY gradlew build.gradle.kts settings.gradle.kts gradle.properties ./
COPY gradle/ gradle/
COPY src/ src/
RUN sh gradlew --no-daemon installDist

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/build/install/ktor-sample/ ./
ENV MEDCARE_HOST=0.0.0.0
CMD ["sh", "bin/ktor-sample"]
