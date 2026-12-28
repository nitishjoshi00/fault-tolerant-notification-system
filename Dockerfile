FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN sh mvnw -B -q dependency:go-offline
COPY src src
COPY web web
RUN sh mvnw -B -q package -DskipTests

FROM eclipse-temurin:17-jre
RUN useradd --system app
USER app
COPY --from=build /src/target/notification-system-*.jar /app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "/app.jar"]
