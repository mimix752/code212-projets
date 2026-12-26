#!/usr/bin/env bash
# Chantier 03 · Manifeste de provenance conservé par le job de confiance (variante documentée :
# le registre de TP ne gère pas les attestations OCI). Il lie SHA, build, digest, JAR et SBOM.
# Si PROVENANCE_CLE est fournie (credential Jenkins), le manifeste est signé en HMAC-SHA256.
set -euo pipefail
source target/image.env
JAR_SHA="$(sha256sum target/code212-projets.jar | cut -d' ' -f1)"
SBOM_SHA="$(sha256sum target/sbom.json | cut -d' ' -f1)"

cat > target/provenance.json <<EOT
{
  "type": "code212/provenance/v1",
  "commit": "${GIT_COMMIT}",
  "buildNumber": "${BUILD_NUMBER}",
  "job": "${JOB_NAME:-local}",
  "buildUrl": "${BUILD_URL:-local}",
  "image": "${IMAGE}",
  "tag": "${TAG}",
  "digest": "${DIGEST}",
  "jarSha256": "${JAR_SHA}",
  "sbom": "sbom.json",
  "sbomSha256": "${SBOM_SHA}",
  "sbomPerimetre": "JAR applicatif et dépendances Maven d'exécution (compile + runtime), hors image de base",
  "genereLe": "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
}
EOT

if [[ -n "${PROVENANCE_CLE:-}" ]]; then
  openssl dgst -sha256 -hmac "${PROVENANCE_CLE}" -r target/provenance.json | cut -d' ' -f1 > target/provenance.json.sig
  echo "Provenance signée (HMAC-SHA256)"
else
  sha256sum target/provenance.json | cut -d' ' -f1 > target/provenance.json.sha256
  echo "Provenance non signée : empreinte SHA-256 seulement (définir PROVENANCE_CLE pour signer)"
fi
cat target/provenance.json
