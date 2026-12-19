# syntax=docker/dockerfile:1

# ---------- 1. Build: compile and package with the JDK ----------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Build files first (change rarely)
COPY mvnw ./
COPY .mvn/ .mvn/
COPY pom.xml ./
COPY job-hunt-agent-domain/pom.xml job-hunt-agent-domain/
COPY job-hunt-agent-app/pom.xml job-hunt-agent-app/
RUN chmod +x mvnw

# Sources (change often)
COPY job-hunt-agent-domain/src job-hunt-agent-domain/src
COPY job-hunt-agent-app/src job-hunt-agent-app/src

# Maven repo cached between builds via BuildKit
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -pl job-hunt-agent-app -am package -DskipTests

# ---------- 2. Extract Spring Boot layers ----------
FROM eclipse-temurin:21-jre AS extract
WORKDIR /extract
COPY --from=build /workspace/job-hunt-agent-app/target/job-hunt-agent-app-*.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# ---------- 3. Runtime: JRE only, non-root ----------
FROM eclipse-temurin:21-jre
LABEL org.opencontainers.image.source="https://github.com/ravikamble87/job-hunt-agent" \
      org.opencontainers.image.authors="Ravi Kamble"
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app

# Least-changing layers first, so code changes rebuild only the last layer
COPY --from=extract /extract/extracted/dependencies/ ./
COPY --from=extract /extract/extracted/spring-boot-loader/ ./
COPY --from=extract /extract/extracted/snapshot-dependencies/ ./
COPY --from=extract /extract/extracted/application/ ./

USER app
# Listen on all interfaces inside the container; the published port decides who can reach it.
ENV SERVER_ADDRESS=0.0.0.0
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-Duser.timezone=UTC", "org.springframework.boot.loader.launch.JarLauncher"]