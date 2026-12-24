# The backend: the API only. The UI has its own image (frontend/Dockerfile).
#   docker build -t recon-backend .

# Stage 1: build the jar
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
# The dependencies first: downloaded again only when pom.xml changes.
COPY pom.xml .
RUN mvn -B dependency:go-offline -Dskip.npm -Dskip.installnodenpm
COPY src ./src
# The tests start their own containers, so run them before building the image.
RUN mvn -B package -DskipTests -Dskip.npm -Dskip.installnodenpm

# Stage 2: run it
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --no-create-home appuser
COPY --from=build /app/target/agentic-recon-*.jar app.jar
USER appuser
# Reachable from other containers. Don't publish 8081 (health and metrics).
ENV SERVER_ADDRESS=0.0.0.0 MANAGEMENT_ADDRESS=0.0.0.0
EXPOSE 8080 8081
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
