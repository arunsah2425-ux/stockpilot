# StockPilot public deployment image (Java 17)
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -DskipTests dependency:go-offline || true
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /app/target/stockpilot-1.0.0.jar app.jar
# Hosting sites (Render etc.) give the port in the PORT environment variable.
ENV PORT=8080
EXPOSE 8080
# Render free tier has only 512 MB RAM. Without a limit the JVM can use
# too much memory after startup and Render kills the app (502 error).
# These limits keep StockPilot safely inside the free tier.
ENTRYPOINT ["java", "-Xmx300m", "-XX:MaxMetaspaceSize=128m", "-XX:+UseSerialGC", "-Xss512k", "-jar", "app.jar"]
