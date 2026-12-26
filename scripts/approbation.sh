#!/usr/bin/env bash
# Barrière de recette : un digest ne part en recette que s'il a été autorisé par l'encadrant
# sur la plateforme (GET /api/approbations/{digest}).
# Usage : scripts/approbation.sh attendre <digest>   → 0 si autorisé, 1 sinon (boucle waitUntil)
#         scripts/approbation.sh exiger   <digest>   → 0 si autorisé, échec sinon
set -uo pipefail
MODE="${1:?attendre|exiger}"; DIGEST="${2:?digest}"
URL="${PLATEFORME_URL:-http://host.docker.internal:8090}/api/approbations/${DIGEST}"
REPONSE="$(curl -sS -m 10 -w '\n%{http_code}' "${URL}" 2>&1)"
CODE="$(echo "${REPONSE}" | tail -1)"
CORPS="$(echo "${REPONSE}" | head -n -1)"
if [[ "${CODE}" == "200" ]]; then
  VERSION="$(echo "${CORPS}" | sed -n 's/.*"version":"\([^"]*\)".*/\1/p')"
  REVISION="$(echo "${CORPS}" | sed -n 's/.*"revision":"\([^"]*\)".*/\1/p')"
  echo "Digest ${DIGEST} autorisé par l'encadrant pour ${VERSION} (${REVISION})"
  exit 0
fi
echo "Digest ${DIGEST} pas encore autorisé (HTTP ${CODE})"
[[ "${MODE}" == "attendre" ]] && exit 1
echo "REFUSÉ : ce digest n'a pas été autorisé, il ne peut pas partir en recette"
exit 1
