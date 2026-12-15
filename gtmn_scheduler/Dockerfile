FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY src src
RUN mvn -B clean package

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
COPY --from=build /build/target/*.jar app.jar
USER 10001
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s CMD bash -c 'exec 3<>/dev/tcp/localhost/8080 && printf "GET /api/healthcheck HTTP/1.0\r\n\r\n" >&3 && grep -q "^HTTP/.* 200" <&3'
ENTRYPOINT ["java","-jar","app.jar"]
