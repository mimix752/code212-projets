#!/usr/bin/env bash
# Chantier 03 · Construit l'image liée au commit, la publie dans le registre et relève son digest.
# Entrées : GIT_COMMIT, BUILD_NUMBER, REGISTRE (défaut localhost:5000). Sortie : target/image.env
set -euo pipefail
: "${GIT_COMMIT:?GIT_COMMIT manquant}"
: "${BUILD_NUMBER:?BUILD_NUMBER manquant}"
REGISTRE="${REGISTRE:-localhost:5000}"
IMAGE="${REGISTRE}/code212-projets"
TAG="${GIT_COMMIT:0:12}"

test -f target/code212-projets.jar || { echo "JAR absent : lancer mvn clean verify d'abord"; exit 1; }

docker build --pull \
  --build-arg GIT_COMMIT="${GIT_COMMIT}" --build-arg BUILD_NUMBER="${BUILD_NUMBER}" \
  -t "${IMAGE}:${TAG}" -t "${IMAGE}:build-${BUILD_NUMBER}" .
docker push "${IMAGE}:${TAG}"
docker push "${IMAGE}:build-${BUILD_NUMBER}"

REPO_DIGEST="$(docker inspect --format='{{range .RepoDigests}}{{println .}}{{end}}' "${IMAGE}:${TAG}" | grep "^${IMAGE}@" | head -1)"
DIGEST="${REPO_DIGEST#*@}"
[[ "${DIGEST}" =~ ^sha256:[0-9a-f]{64}$ ]] || { echo "Digest introuvable après push"; exit 1; }

cat > target/image.env <<EOT
IMAGE=${IMAGE}
TAG=${TAG}
DIGEST=${DIGEST}
REFERENCE=${IMAGE}@${DIGEST}
EOT
echo "Image publiée : ${IMAGE}:${TAG}"
echo "Digest       : ${DIGEST}"
