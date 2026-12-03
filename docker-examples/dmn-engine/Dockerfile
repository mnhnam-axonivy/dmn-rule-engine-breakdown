# KIE decision service built from the .dmn files of the build context "models". Without compose:
#   docker build --build-context models=../../rule-engine-demo/dmn -t axonivy-rule-engine-dmn-engine .

FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml .
# own layer: a changed model does not download the dependencies again
RUN mvn --batch-mode --quiet dependency:go-offline
COPY src src
COPY --from=models *.dmn src/main/resources/
RUN mvn --batch-mode --quiet package -DskipTests

FROM eclipse-temurin:21-jre
LABEL org.opencontainers.image.title="Axon Ivy Rules Engine: DMN engine" \
      org.opencontainers.image.description="The decision service of Apache KIE, with the DMN models of an Ivy project" \
      org.opencontainers.image.licenses="Apache-2.0"
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
RUN useradd --uid 1001 --no-create-home --shell /usr/sbin/nologin rules
WORKDIR /app
COPY --from=build --chown=1001:0 /build/target/quarkus-app/ /app/
USER 1001
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/quarkus-run.jar"]
