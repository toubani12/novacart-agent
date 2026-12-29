FROM maven:3.9-eclipse-temurin-21@sha256:99e61abcff91a9b1333463bd8451fb18495d6eba9250ac66a338b518f8278320 AS build
WORKDIR /code
COPY backend/pom.xml .
RUN --mount=type=cache,id=nova-maven,target=/root/.m2/repository mvn -B -ntp compile
COPY backend/src/main src/main
RUN --mount=type=cache,id=nova-maven,target=/root/.m2/repository mvn -B -ntp -Dmaven.test.skip=true package
FROM eclipse-temurin:21-jre@sha256:d77e090ae1f6970c047b443c6f0a6c1358b0426d44432bb5a7753408cd43de0d
WORKDIR /app
COPY --from=build /code/target/novacart-2.0.0.jar app.jar
COPY data /data
USER 10001
EXPOSE 8187
ENTRYPOINT ["java","-jar","app.jar"]
