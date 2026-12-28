FROM eclipse-temurin:25-jre
WORKDIR /app
COPY target/samnat-synth-web-*.jar app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
