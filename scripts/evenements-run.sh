#!/usr/bin/env bash
# Chantier 06 · Exporte les événements du run Jenkins au format du CSV d'exemple :
# commit, build et déploiement partagent le même identifiant de révision.
# Usage : scripts/evenements-run.sh <VERSION> <EVENEMENT> [digest]
set -euo pipefail
VERSION="${1:?version}"; EVT="${2:?evenement}"; DIGEST="${3:-}"
FICHIER=mesures-run/evenements-run.csv
mkdir -p mesures-run
[[ -f "${FICHIER}" ]] || echo "horodatage,projet,version,revision,evenement,build,digest" > "${FICHIER}"
if [[ "${EVT}" == "COMMIT" ]]; then
  H="$(TZ=UTC git log -1 --date=format-local:%Y-%m-%dT%H:%M:%SZ --format=%cd "${GIT_COMMIT}")"
  echo "${H},code212-projets,${VERSION},${GIT_COMMIT},COMMIT,," >> "${FICHIER}"
else
  echo "$(date -u +%Y-%m-%dT%H:%M:%SZ),code212-projets,${VERSION},${GIT_COMMIT},${EVT},${BUILD_NUMBER},${DIGEST}" >> "${FICHIER}"
fi
