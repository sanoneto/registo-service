FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q dependency:go-offline
COPY src ./src
RUN mvn -q -Pcommercial-release package -DskipTests

FROM eclipse-temurin:21-jre
RUN apt-get update \
    && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-por util-linux ffmpeg \
    && tesseract --list-langs | grep -Fx por \
    && ffprobe -version > /dev/null \
    && test -x /usr/bin/prlimit \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
ARG GUIDED_NEW_PLANS=false
ENV TRAINING_GUIDED_NEWPLANS=${GUIDED_NEW_PLANS}
EXPOSE 8083
ENTRYPOINT ["java", "--enable-preview", "-jar", "app.jar"]
