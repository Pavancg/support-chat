# Runtime image only: the jar is built beforehand on your Mac with `mvn clean install`.
# JRE (not JDK): the container only runs Java, it never compiles it, so a smaller image with less to patch.
FROM eclipse-temurin:21-jre

# Run as a normal user, not root: if the app were ever compromised, the attacker would not be root.
RUN groupadd --system app && useradd --system --gid app --no-create-home app

WORKDIR /app
COPY --chown=app:app target/assistant-service-0.0.1-SNAPSHOT.jar app.jar
USER app

# Documents the port the app listens on (server.port in application.yml).
EXPOSE 8200

# Size the JVM from the container's memory limit, not the whole node's memory,
# and exit on OutOfMemoryError so Kubernetes restarts the pod instead of leaving it half-alive.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
