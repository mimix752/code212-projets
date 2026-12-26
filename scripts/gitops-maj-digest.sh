#!/usr/bin/env bash
# Chantier 04 · Prépare la modification Git de la configuration de recette : l'image est déclarée
# PAR DIGEST. Jenkins produit le patch seulement après verifier-digest.sh ; l'intégration dans
# Git (commit sur main) est l'étape GitOps, faite ensuite par l'équipe.
# Usage : scripts/gitops-maj-digest.sh sha256:<64hex>
set -euo pipefail
DIGEST="${1:?digest attendu}"
[[ "${DIGEST}" =~ ^sha256:[0-9a-f]{64}$ ]] || { echo "Digest invalide"; exit 1; }
sed -i -E "s/^(\s*digest: ).*/\1${DIGEST}/" deploy/recette/kustomization.yaml
sed -i -E "s#(image: [^@]+)@sha256:[0-9a-f]{64}#\1@${DIGEST}#" deploy/recette/deployment.yaml
mkdir -p target/gitops
git diff -- deploy/recette > target/gitops/recette.patch || true
echo "Patch GitOps : target/gitops/recette.patch"
cat target/gitops/recette.patch
