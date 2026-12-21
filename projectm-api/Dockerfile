FROM eclipse-temurin:21-jre
WORKDIR /app
COPY target/*.jar app.jar
RUN useradd --system --no-create-home app
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
