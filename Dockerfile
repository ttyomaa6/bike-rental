FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
COPY src ./src
RUN mvn -B package -DskipTests \
    org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies -DincludeScope=runtime

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/target/bike-rental-1.0-SNAPSHOT.jar app.jar
COPY --from=build /workspace/target/dependency lib
ENTRYPOINT ["java", "-cp", "app.jar:lib/*", "Application", "--monitoring", "0.0.0.0"]
