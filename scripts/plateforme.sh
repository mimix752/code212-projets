#!/usr/bin/env bash
# Publie une action de Jenkins sur la plateforme Code 212, retrouvée par le SHA de la révision.
# Usage : scripts/plateforme.sh <build|image|recette> '<json>'
# La plateforme est facultative : si elle ne répond pas, le pipeline le signale sans s'arrêter.
set -uo pipefail
ACTION="${1:?action}"; CORPS="${2:?json}"
URL="${PLATEFORME_URL:-http://host.docker.internal:8090}/api/projets/${PROJET:-code212-projets}/revisions/${GIT_COMMIT}/${ACTION}"
# Clé d'API de Jenkins (credential code212-plateforme) : la plateforme refuse tout résultat sans elle
EN_TETES=(-H 'Content-Type: application/json')
[[ -n "${CLE_API_JENKINS:-}" ]] && EN_TETES+=(-H "X-Cle-Api: ${CLE_API_JENKINS}")
REPONSE="$(curl -sS -m 10 -w '\n%{http_code}' "${EN_TETES[@]}" -d "${CORPS}" "${URL}" 2>&1)"
CODE="$(echo "${REPONSE}" | tail -1)"
echo "Plateforme ${ACTION} → HTTP ${CODE} : $(echo "${REPONSE}" | head -n -1)"
case "${CODE}" in
  2*) ;;
  404) echo "Aucune soumission pour ${GIT_COMMIT} : déposer la version dans l'interface pour suivre son état." ;;
  401|503) echo "Clé de Jenkins absente ou différente de CLE_API_JENKINS sur la plateforme : résultat refusé." ;;
  *) echo "Plateforme injoignable ou action refusée (voir ci-dessus)." ;;
esac
exit 0
