FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B --no-transfer-progress -DskipTests \
    -Dmaven.wagon.http.retryHandler.count=3 package

FROM flink:2.0.2-java17

# Copy the built jar
COPY --from=build /build/target/flink-recommendation-jobs-2.0.0.jar /opt/flink/usrlib/recommendation-jobs.jar

# The job will be submitted via flink run command
# docker exec rec-flink-jobmanager flink run /opt/flink/usrlib/recommendation-jobs.jar
