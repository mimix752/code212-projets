#!/usr/bin/env bash
# Chantier 03 · Contrôle avant promotion : l'image candidate doit être celle du build validé.
# Usage : scripts/verifier-digest.sh [reference_candidate]   (défaut : l'image construite)
# Exit 0 = ACCEPTÉ, 1 = REFUSÉ. Trace : target/controle-digest.txt
set -euo pipefail
source target/image.env
champ() { sed -n "s/.*\"$1\": \"\([^\"]*\)\".*/\1/p" target/provenance.json; }
ATTENDU="$(champ digest)"
COMMIT_PROV="$(champ commit)"
CANDIDATE="${1:-${REFERENCE}}"

refuser() { echo "REFUSÉ : $1" | tee target/controle-digest.txt; exit 1; }

# 1. Intégrité / authenticité du manifeste de provenance
if [[ -f target/provenance.json.sig ]]; then
  [[ -n "${PROVENANCE_CLE:-}" ]] || refuser "manifeste signé mais clé absente"
  CALC="$(openssl dgst -sha256 -hmac "${PROVENANCE_CLE}" -r target/provenance.json | cut -d' ' -f1)"
  [[ "${CALC}" == "$(cat target/provenance.json.sig)" ]] || refuser "signature de provenance invalide"
else
  [[ "$(sha256sum target/provenance.json | cut -d' ' -f1)" == "$(cat target/provenance.json.sha256)" ]] \
    || refuser "empreinte du manifeste modifiée"
fi

# 2. La provenance concerne bien le commit construit
[[ "${COMMIT_PROV}" == "${GIT_COMMIT}" ]] || refuser "provenance du commit ${COMMIT_PROV}, build du commit ${GIT_COMMIT}"

# 3. Digest réel de l'image candidate
if [[ "${CANDIDATE}" == *@sha256:* ]]; then
  OBSERVE="${CANDIDATE#*@}"
else
  docker pull "${CANDIDATE}" >/dev/null
  OBSERVE="$(docker inspect --format='{{range .RepoDigests}}{{println .}}{{end}}' "${CANDIDATE}" | head -1)"
  OBSERVE="${OBSERVE#*@}"
fi

{
  echo "Image candidate : ${CANDIDATE}"
  echo "Digest observé  : ${OBSERVE}"
  echo "Digest attendu  : ${ATTENDU} (build ${BUILD_NUMBER}, commit ${GIT_COMMIT})"
} | tee target/controle-digest.txt

[[ "${OBSERVE}" == "${ATTENDU}" ]] || refuser "le digest de l'image candidate ne correspond pas à l'image attestée"
echo "ACCEPTÉ : l'image candidate est celle du build validé" | tee -a target/controle-digest.txt
