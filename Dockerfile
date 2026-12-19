FROM eclipse-temurin:21-jdk AS builder
WORKDIR /src
COPY .mvn/ .mvn/
COPY pom.xml mvnw ./
RUN chmod +x mvnw
COPY src/ src/
RUN ./mvnw -B -ntp -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=builder /src/target/backend-*.jar app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java","-Duser.timezone=UTC","-jar","app.jar"]
