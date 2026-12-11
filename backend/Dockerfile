# Production image for the CT backend (used by Railway; works on any Docker host).
# Build: docker build -t ct-backend backend   Run: needs DB_URL, DB_USER, DB_PASSWORD, APP_JWT_SECRET (see README).

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
# Dependencies first, so a code-only change reuses this layer
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q package -DskipTests && cp target/ct-*.jar /app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 ct
USER ct
COPY --from=build /app.jar /app/app.jar
# Keep the heap inside the container's memory limit
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
