FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY src src
# All services share this cache. Locked, so only one Gradle build runs at a time
RUN --mount=type=cache,id=julnow-gradle,target=/root/.gradle,sharing=locked sh gradlew bootJar --no-daemon

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN adduser -S app
COPY --from=build /app/build/libs/*.jar app.jar
USER app
EXPOSE 8081
ENTRYPOINT ["java", "-Xmx300m", "-jar", "app.jar"]
