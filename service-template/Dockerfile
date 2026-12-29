# Packages what `./gradlew installDist` builds, on a runtime with no shell and no root. The build runs outside Docker, where the
# credentials of GitHub Packages already are, so no secret enters an image layer.
#
#   ./gradlew installDist && docker build -t <image> .
FROM gcr.io/distroless/java25-debian13:nonroot

LABEL description="ThinkLab IT Lab Sample Registry"
LABEL git-repo="https://github.com/fernan-89/micronaut-it-lab-sample-registry-service"

WORKDIR /app

# The service and everything it needs, flat on the classpath.
COPY --chown=nonroot:nonroot build/install/*/lib/*.jar /app/

# ZGC for low pause times under Netty/Reactor; heap capped relative to the container limit.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50.0 -XX:+UseZGC -XX:+UseStringDeduplication"
ENV MICRONAUT_SERVER_PORT=8080

# Default database of this service; override MONGODB_URI per environment.
ENV MONGODB_URI="mongodb://localhost:27017/thinklab_it_lab_sample_registry_db"

EXPOSE 8080

ENTRYPOINT ["java", "-cp", "/app/*", "com.thinklab.Application"]
