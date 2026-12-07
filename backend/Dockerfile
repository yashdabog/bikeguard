# Stage 1: Build with Maven
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn clean package -DskipTests

# Stage 2: Run with lightweight JRE
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/target/bikeguard-backend-1.0.0.jar app.jar

# 8080 = ESP32 TCP Socket, 8081 = HTTP REST & WebSocket
EXPOSE 8080 8081

ENTRYPOINT ["java", "-jar", "app.jar", "--server.port=8081"]
