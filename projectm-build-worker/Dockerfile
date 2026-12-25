FROM eclipse-temurin:21-jdk
WORKDIR /app
COPY target/*.jar app.jar
COPY libs/visual-runtime.jar /app/libs/visual-runtime.jar
COPY target/libs/spigot-api.jar /app/libs/spigot-api.jar
ENV SPIGOT_API_PATH=/app/libs/spigot-api.jar \
    VISUAL_RUNTIME_PATH=/app/libs/visual-runtime.jar
# The compiler process runs as the same user as the worker, so it could read the passwords from
# /proc/1/environ. Linux hides the memory and the environment of a process whose binary its user may
# run but not read. The shell matters: Docker still holds root's file access while it starts the first
# program, and that would switch the protection off.
RUN useradd --system --no-create-home app && chmod 711 "$JAVA_HOME/bin/java"
USER app
ENTRYPOINT ["sh", "-c", "exec java -jar /app/app.jar"]
