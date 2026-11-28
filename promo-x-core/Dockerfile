# 1) Build the image
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace

# Cache Maven wrapper, settings/config, and dependencies first
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

# Copy source and build the fat JAR
COPY src ./src
RUN ./mvnw package -DskipTests -B

# 2) Setup runtime environment using JRE
FROM eclipse-temurin:25-jre
WORKDIR /app

# Run as a non root user
RUN useradd -r -u 10001 -g root appuser
USER 10001


COPY --from=build --chown=10001:root /workspace/target/promox-core.jar promox-core.jar

EXPOSE 8000

CMD ["java", "-jar", "/app/promox-core.jar"]