#!/usr/bin/env bash
# Chantier 04 (mode sans cluster) · Recette locale pilotée par Git : le digest lancé est celui
# déclaré dans deploy/recette/kustomization.yaml. Relève la révision Git de configuration,
# l'image réellement lancée et la santé du service.
# Variables : REGISTRE (localhost:5000), RECETTE_PORT (18080), RECETTE_HOTE (host.docker.internal)
#             DIGEST_APPROUVE : digest autorisé par l'encadrant ; la recette échoue si l'image lancée diffère
set -euo pipefail
REGISTRE="${REGISTRE:-localhost:5000}"
PORT="${RECETTE_PORT:-18080}"
HOTE="${RECETTE_HOTE:-host.docker.internal}"
DIGEST="$(sed -n -E 's/^\s*digest: (sha256:[0-9a-f]{64}).*/\1/p' deploy/recette/kustomization.yaml)"
[[ -n "${DIGEST}" ]] || { echo "Aucun digest déclaré dans deploy/recette/kustomization.yaml"; exit 1; }
REF="${REGISTRE}/code212-projets@${DIGEST}"
REVISION_CONFIG="$(git log -1 --format=%H -- deploy/recette 2>/dev/null || echo non-versionnee)"

docker rm -f code212-recette >/dev/null 2>&1 || true
docker run -d --name code212-recette -p "${PORT}:8080" "${REF}" >/dev/null

SANTE="KO"
for i in $(seq 1 30); do
  if curl -fsS "http://${HOTE}:${PORT}/health" 2>/dev/null | grep -q '^ok'; then SANTE="OK"; break; fi
  if curl -fsS "http://localhost:${PORT}/health" 2>/dev/null | grep -q '^ok'; then SANTE="OK"; break; fi
  sleep 2
done
LANCEE="$(docker inspect --format='{{.Config.Image}}' code212-recette)"
OBSERVE="${LANCEE#*@}"

mkdir -p target/recette
cat > target/recette/resultat.txt <<EOT
Révision Git de configuration : ${REVISION_CONFIG}
Digest déclaré dans Git       : ${DIGEST}
Image réellement lancée       : ${LANCEE}
Digest observé                : ${OBSERVE}
Digest approuvé               : ${DIGEST_APPROUVE:-non fourni}
Santé /health                 : ${SANTE}
Horodatage                    : $(date -u +%Y-%m-%dT%H:%M:%SZ)
EOT
cat target/recette/resultat.txt
echo "${OBSERVE}" > target/recette/digest-observe.txt
echo "${SANTE}" > target/recette/sante.txt
[[ "${SANTE}" == "OK" ]] || { echo "RECETTE EN ÉCHEC : /health ne répond pas"; exit 1; }
[[ "${OBSERVE}" == "${DIGEST}" ]] || { echo "RECETTE EN ÉCHEC : l'image lancée n'est pas celle déclarée dans Git"; exit 1; }
if [[ -n "${DIGEST_APPROUVE:-}" && "${OBSERVE}" != "${DIGEST_APPROUVE}" ]]; then
  echo "RECETTE EN ÉCHEC : le digest déployé diffère du digest approuvé"; exit 1
fi
echo "RECETTE OK"
