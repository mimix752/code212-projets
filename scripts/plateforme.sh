#!/usr/bin/env bash
# Publie une action de Jenkins sur la plateforme Code 212, retrouvée par le SHA de la révision.
# Usage : scripts/plateforme.sh <build|approbation|recette> '<json>'
# La plateforme est facultative : si elle ne répond pas, le pipeline le signale sans s'arrêter.
set -uo pipefail
ACTION="${1:?action}"; CORPS="${2:?json}"
URL="${PLATEFORME_URL:-http://host.docker.internal:8090}/api/projets/${PROJET:-code212-projets}/revisions/${GIT_COMMIT}/${ACTION}"
REPONSE="$(curl -sS -m 10 -w '\n%{http_code}' -H 'Content-Type: application/json' -d "${CORPS}" "${URL}" 2>&1)"
CODE="$(echo "${REPONSE}" | tail -1)"
echo "Plateforme ${ACTION} → HTTP ${CODE} : $(echo "${REPONSE}" | head -n -1)"
case "${CODE}" in
  2*) ;;
  404) echo "Aucune soumission pour ${GIT_COMMIT} : déposer la version dans l'interface pour suivre son état." ;;
  *) echo "Plateforme injoignable ou action refusée (voir ci-dessus)." ;;
esac
exit 0
