FROM eclipse-temurin:25-jdk AS build
RUN apt-get update && apt-get install -y --no-install-recommends unzip \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B verify && cp target/*.jar /agentu.jar

FROM eclipse-temurin:25-jre
WORKDIR /opt/agentu
COPY --from=build /agentu.jar ./agentu.jar
RUN install -d -o 1000 -g 1000 -m 0700 /var/lib/agentu
USER 1000:1000
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/opt/agentu/agentu.jar"]
