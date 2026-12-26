#!/usr/bin/env bash
# Chantier 05 (mode sans cluster) · SIMULATION du déploiement progressif :
# deux conteneurs de la même image sous la même charge, la candidate pouvant être ralentie.
# Métrique : latence p95 de GET /api/soumissions. Seuil, nombre minimal de requêtes et durée
# d'observation sont fixés ci-dessous. Si la candidate dépasse le seuil, elle est interrompue
# et la version stable reste accessible.
set -euo pipefail
REGISTRE="${REGISTRE:-localhost:5000}"
HOTE="${RECETTE_HOTE:-host.docker.internal}"
DIGEST="${1:-$(sed -n -E 's/^\s*digest: (sha256:[0-9a-f]{64}).*/\1/p' deploy/recette/kustomization.yaml)}"
DELAI_CANDIDATE_MS="${DELAI_CANDIDATE_MS:-250}"   # 0 = candidate saine, >0 = variante dégradée
REQUETES="${REQUETES:-200}"                        # nombre minimal de requêtes par version
SEUIL_P95_MS="${SEUIL_P95_MS:-150}"
REF="${REGISTRE}/code212-projets@${DIGEST}"
OUT=target/canary
mkdir -p "${OUT}"

demarrer() { docker rm -f "$1" >/dev/null 2>&1 || true; docker run -d --name "$1" -p "$2:8080" -e DELAI_MS="$3" "${REF}" >/dev/null; }
url() { if curl -fsS "http://${HOTE}:$1/health" >/dev/null 2>&1; then echo "http://${HOTE}:$1"; else echo "http://localhost:$1"; fi; }
attendre() { for i in $(seq 1 30); do curl -fsS "http://${HOTE}:$1/health" >/dev/null 2>&1 && return 0; curl -fsS "http://localhost:$1/health" >/dev/null 2>&1 && return 0; sleep 2; done; return 1; }
mesurer() { # $1 nom $2 base_url
  echo "requete,latence_ms" > "${OUT}/mesures-$1.csv"
  local debut; debut=$(date +%s)
  for i in $(seq 1 "${REQUETES}"); do
    t=$(curl -fsS -o /dev/null -w '%{time_total}' "$2/api/soumissions")
    echo "${i},$(awk -v t="$t" 'BEGIN{printf "%.1f", t*1000}')" >> "${OUT}/mesures-$1.csv"
  done
  echo $(( $(date +%s) - debut ))
}
p95() { tail -n +2 "$1" | cut -d, -f2 | sort -n | awk '{a[NR]=$1} END{i=int(NR*0.95+0.999); if(i<1)i=1; print a[i]}'; }
p50() { tail -n +2 "$1" | cut -d, -f2 | sort -n | awk '{a[NR]=$1} END{i=int(NR*0.50+0.999); if(i<1)i=1; print a[i]}'; }

demarrer code212-stable 18081 0
demarrer code212-candidate 18082 "${DELAI_CANDIDATE_MS}"
attendre 18081 && attendre 18082
DUREE_S=$(mesurer stable "$(url 18081)")
DUREE_C=$(mesurer candidate "$(url 18082)")
P95_S=$(p95 "${OUT}/mesures-stable.csv"); P95_C=$(p95 "${OUT}/mesures-candidate.csv")
P50_S=$(p50 "${OUT}/mesures-stable.csv"); P50_C=$(p50 "${OUT}/mesures-candidate.csv")

if awk -v p="${P95_C}" -v s="${SEUIL_P95_MS}" 'BEGIN{exit !(p<=s)}'; then
  DECISION="PROMOTION : la candidate respecte le seuil"
else
  DECISION="INTERRUPTION : la candidate dépasse le seuil, elle est arrêtée"
  docker rm -f code212-candidate >/dev/null
fi
STABLE_OK=$(curl -fsS "$(url 18081)/health" 2>/dev/null | head -1 || echo "KO")

cat > "${OUT}/decision.md" <<EOT
# Chantier 05 · Décision (SIMULATION du déploiement progressif, mode sans cluster)

| | Stable | Candidate |
|---|---|---|
| Image | ${REF} | ${REF} |
| DELAI_MS | 0 | ${DELAI_CANDIDATE_MS} |
| Requêtes | ${REQUETES} | ${REQUETES} |
| Durée d'observation (s) | ${DUREE_S} | ${DUREE_C} |
| Latence p50 (ms) | ${P50_S} | ${P50_C} |
| Latence p95 (ms) | ${P95_S} | ${P95_C} |

Métrique : latence p95 de GET /api/soumissions · Seuil : p95 ≤ ${SEUIL_P95_MS} ms · Minimum : ${REQUETES} requêtes

**Décision : ${DECISION}**

Version stable après décision : /health → ${STABLE_OK}
EOT
cat "${OUT}/decision.md"
