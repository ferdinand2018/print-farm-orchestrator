FROM eclipse-temurin:21-jre-jammy

WORKDIR /app
COPY --chown=10001:10001 app/build/libs/print-farm-orchestrator.jar /app/application.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:+ExitOnOutOfMemoryError", "-XX:MaxRAMPercentage=65", "-jar", "/app/application.jar"]
