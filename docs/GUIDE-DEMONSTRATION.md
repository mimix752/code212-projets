# Guide de démonstration · preuves à capturer

Chaque capture du rapport porte : le numéro du chantier, le numéro de build ou le SHA, l'action
réalisée et ce que la capture prouve.

## 0. Mise en place (une fois)

1. Registre OCI de TP : `docker run -d -p 5000:5000 --restart always --name registre registry:2`
2. Jenkins doit pouvoir lancer `docker` (socket `/var/run/docker.sock` monté dans le conteneur `jenkins`).
3. Credential Jenkins **Secret text** `code212-provenance` (facultatif) : clé de signature de la provenance.
4. Job **Pipeline script from SCM** → dépôt GitHub du projet, branche `*/main`, chemin `Jenkinsfile`.
   Le premier lancement charge les paramètres du pipeline ; lancer ensuite **Build with Parameters**.
5. Plateforme : `docker compose up --build` → http://localhost:8090 (PostgreSQL) ou le JAR en local.

## 1. V1 → TO_FIX

1. Introduire une régression (par exemple dans `Reservation.chevauche`, remplacer
   `debut.isBefore(autre.fin())` par `!debut.isAfter(autre.fin())`), commit, push.
2. Interface → **Déposer une version** : V1 + `git rev-parse HEAD` (+ heure `git log -1 --format=%cI`).
3. Jenkins, `VERSION_LIVREE=V1` → build rouge (rapport JUnit). Interface → **Résultat Jenkins**
   avec le numéro du build et « Contrôles passés » décoché → **TO_FIX**.

## 2. Chantier 01 · persistance réellement testée

1. Copier `demo/chantier01/V3__migration_defectueuse.sql` dans `src/main/resources/db/migration/`,
   push → `DepotJdbcIT` échoue, le pipeline s'arrête avant l'image : **capture rouge**.
2. Supprimer le fichier, push, relancer la même suite → **capture verte** (`target/failsafe-reports`).
3. Dans le rapport, citer `DepotJdbcIT` et la migration en cause.

## 3. Chantier 02 · contrat Pact

1. `CONTRAT_SANS_COMMIT=true` → `ResultatBuildFournisseurPactIT` échoue (champ `commit` absent),
   aucune image n'est publiée : **capture rouge** + `target/reports/pact` archivé.
2. `CONTRAT_SANS_COMMIT=false` → vérification verte : **capture verte**.
3. Le test métier `ServiceSoumissionsTest.refuseBuildDunAutreCommit` reste à côté du contrat.

## 4. V2 → VERIFIED → DEPLOYING → READY → Product Label

1. Corriger la régression, commit, push, **Déposer** V2 avec son SHA.
2. Jenkins `VERSION_LIVREE=V2` → vert. Interface → **Résultat Jenkins** (passé) → **VERIFIED**.
3. Chantier 03 : relever le digest dans `target/image.env` / `provenance.json` (artefacts du build) →
   **Approuver l'image** avec ce digest → **DEPLOYING**. Conserver ce digest.
4. Chantier 04 : stage *Recette* → `target/recette/resultat.txt` (digest lancé + `/health`) →
   **Résultat de recette** avec le digest observé → **READY**.
5. **Attribuer le label** → la ligne V2 montre commit, digest et label liés.

## 5. Chantier 03 · refus d'une image différente

Relancer avec `IMAGE_CANDIDATE=localhost:5000/code212-projets:build-<un autre build>` (ou
`…@sha256:<autre digest>`) → stage *Contrôle du digest* **REFUSÉ** : capture du journal
`target/controle-digest.txt`. Sans paramètre → **ACCEPTÉ**.

## 6. Chantier 04 · révisions et retour arrière (sans cluster)

1. Appliquer `target/gitops/recette.patch` de V2 (digest V2 dans `deploy/recette`), commit, push.
2. Jenkins `RECETTE_DEPUIS_GIT=true` → révision Git de configuration + image V2 lancée.
3. Même chose avec le digest de V3 → image V3 lancée.
4. `git revert <commit du digest V3>`, push, relancer → l'image V2 est de nouveau lancée et `/health` = ok.
   Captures des deux révisions et du retour, plus `git diff` des manifestes.

## 7. Chantier 05 · version dégradée (simulation)

1. `DELAI_CANDIDATE_MS=250` → `target/canary/decision.md` : p95 candidate > 150 ms → **INTERRUPTION**,
   la stable répond toujours.
2. `DELAI_CANDIDATE_MS=0` → **PROMOTION**. Indiquer « mode sans cluster, décision simulée ».

## 8. V3 → DEPLOY_FAILED

Déposer V3 (nouveau commit), Jenkins vert, approuver son digest, puis lancer la recette avec une
autre image (par exemple `RECETTE_DEPUIS_GIT=true` alors que Git déclare encore V2) : le digest
observé diffère du digest approuvé → **Résultat de recette** avec ce digest → **DEPLOY_FAILED**.
Le Product Label est refusé pour V3.

## 9. Chantier 06 · délai et fréquence

1. Calcul vérifié sur `mesures/evenements-exemple.csv` : V2 = 13 min, V1 et V3 exclues
   (test `MesureLivraisonTest` + `target/mesures/exemple.md`).
2. Export de vos événements : interface → **Exporter les événements (CSV)** et
   `target/mesures/evenements-run.csv` de chaque build (commit, build, déploiement, même révision).
3. Avant/après : 3 builds `CACHE_MAVEN=froid` puis 3 builds `CACHE_MAVEN=chaud`, copier les lignes
   de chaque `target/mesures/run.csv` dans `mesures/runs.csv`, puis :
   `java -cp "target/code212-projets.jar;target/lib/*" ma.uca.code212.mesure.MesureLivraison --comparer mesures/runs.csv`
   Indiquer la taille des échantillons, l'état des caches et la limite de la conclusion.
