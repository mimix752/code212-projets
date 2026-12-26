# Chantier 03 : image construite APRÈS « mvn clean verify » à partir du JAR testé.
# Le commit et le numéro de build sont inscrits dans l'image (labels OCI + variables).
FROM eclipse-temurin:17-jre

ARG GIT_COMMIT=inconnu
ARG BUILD_NUMBER=inconnu

LABEL org.opencontainers.image.title="code212-projets" \
      org.opencontainers.image.source="code212-projets" \
      org.opencontainers.image.revision="${GIT_COMMIT}" \
      ma.uca.code212.build="${BUILD_NUMBER}"

WORKDIR /app
COPY target/lib/ lib/
COPY target/code212-projets.jar app.jar

ENV APP_HOST=0.0.0.0 \
    PORT=8080 \
    GIT_COMMIT=${GIT_COMMIT} \
    BUILD_NUMBER=${BUILD_NUMBER}

USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
