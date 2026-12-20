FROM eclipse-temurin:21-jdk AS builder
WORKDIR /src
COPY .mvn/ .mvn/
COPY pom.xml mvnw ./
RUN chmod +x mvnw
COPY src/ src/
RUN ./mvnw -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre
WORKDIR /app
ENV SPRING_PROFILES_ACTIVE=prod
COPY --from=builder /src/target/backend-*.jar app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java","-XX:MaxRAMPercentage=55.0","-XX:+UseSerialGC","-XX:+ExitOnOutOfMemoryError","-Duser.timezone=UTC","-jar","app.jar"]
