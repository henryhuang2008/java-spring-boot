FROM public.ecr.aws/docker/library/eclipse-temurin:21-jdk-jammy AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -s .mvn/docker-settings.xml -q dependency:go-offline
COPY src src
RUN ./mvnw -s .mvn/docker-settings.xml -q -DskipTests package

FROM mirror.gcr.io/library/eclipse-temurin:21-jre-jammy
WORKDIR /app
COPY --from=build /app/target/flashdeal-0.0.1-SNAPSHOT.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
