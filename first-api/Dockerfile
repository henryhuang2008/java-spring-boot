ARG JAVA_BUILD_IMAGE=eclipse-temurin:21-jdk-jammy
ARG JAVA_RUNTIME_IMAGE=eclipse-temurin:21-jre-jammy

FROM ${JAVA_BUILD_IMAGE} AS build
ARG MVNW_REPOURL
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 --mount=type=secret,id=maven_settings if [ -f /run/secrets/maven_settings ]; then ./mvnw -s /run/secrets/maven_settings -B -ntp -DskipTests package; else ./mvnw -B -ntp -DskipTests package; fi

FROM ${JAVA_RUNTIME_IMAGE}
WORKDIR /app
RUN groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app app
COPY --from=build --chown=app:app /build/target/expense-tracker-0.0.1-SNAPSHOT.jar /app/expense-tracker.jar
COPY --chown=app:app docker/healthcheck.sh /app/healthcheck.sh
RUN sed -i 's/\r$//' /app/healthcheck.sh
USER app
ENV SPRING_PROFILES_ACTIVE=production
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --start-period=45s --retries=3 CMD ["bash", "/app/healthcheck.sh"]
ENTRYPOINT ["java", "-jar", "/app/expense-tracker.jar"]
