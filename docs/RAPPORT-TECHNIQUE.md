# Rapport technique · Code 212 Projets

ENSA Marrakech · Qualité logiciel · Projet de classe 02 · Dépôt : https://github.com/mimix752/code212-projets

> Chaque capture indique le numéro du chantier, le numéro de build ou le SHA, l'action réalisée et
> ce qu'elle prouve. Les numéros de build et les SHA ci-dessous sont ceux des exécutions réelles du
> Jenkins du labo (`code212-projets`, http://localhost:8081).

## 1. Point de départ et architecture

La base est l'application Java 17 du TP Jenkins (réservation de matériel, `/health`, tests JUnit,
Jenkinsfile avec JUnit et JaCoCo). Elle est étendue avec le domaine des soumissions, organisé en
couches indépendantes :

| Couche | Paquet | Rôle |
|---|---|---|
| Domaine | `soumissions` | `Soumission`, `Statut`, `Evenement`, règles du parcours dans `ServiceSoumissions` |
| Persistance | `soumissions` | interface `DepotSoumissions`, implémentations `DepotEnMemoire` et `DepotJdbc` (Flyway) |
| Contrat | `contrat` | `ClientResultatBuild` (consommateur) et `FournisseurResultatBuild` (fournisseur de test) |
| Mesures | `mesure` | `MesureLivraison` : délai commit → recette, fréquence, comparaison de runs |
| Web | `web` | API JSON `ApiSoumissions`, interface `PagesStatiques` (HTML/CSS/JS sans framework) |

Le service ne dépend que du contrat `DepotSoumissions` : passer de la mémoire à PostgreSQL ne change
aucune règle. Les règles vivent dans un seul service, testé sans base (`ServiceSoumissionsTest`) et
avec PostgreSQL (`DepotJdbcIT`).

Règles appliquées :
- unicité projet/révision (contrainte SQL `uq_soumission_projet_revision`) ;
- un résultat de build associé à un autre SHA est refusé ;
- la répétition du même résultat est idempotente, un résultat contradictoire est refusé ;
- le Product Label n'est attribué qu'à une version `READY`.

Jenkins publie ses résultats sur la plateforme en retrouvant la soumission **par son SHA**
(`POST /api/projets/{projet}/revisions/{sha}/{build|approbation|recette}`).

## 2. Parcours réel V1 → V2 → V3

| Version | Commit | Build | Résultat Jenkins | État sur la plateforme |
|---|---|---|---|---|
| V1 (régression sur les créneaux adjacents) | `020a15a` | #3 | FAILURE (test `creneauxAdjacentsSontAutorises`) | TO_FIX |
| V2 (correction) | `f697987` | #4 | SUCCESS | VERIFIED → DEPLOYING → READY |
| V3 (route de santé renommée en `/sante`) | à compléter | à compléter | build vert, recette en échec | DEPLOY_FAILED |

Captures : Stage View des builds #3 et #4 · page de la plateforme avec V1, V2, V3 · Product Label de V2.

## 3. Chantiers

### 01 · Persister et tester avec PostgreSQL
- Migrations Flyway `V1__creer_soumissions.sql`, `V2__creer_evenements.sql` ; dépôt `DepotJdbc`.
- `DepotJdbcIT` (Failsafe) démarre un PostgreSQL 16 éphémère par Testcontainers : persistance de SHA,
  statut, build et digest ; V1 et V2 séparées ; unicité ; rejet d'un build d'un autre SHA ; idempotence.
- Migration défectueuse : `demo/chantier01/V3__migration_defectueuse.sql` copiée dans `db/migration`
  → `DepotJdbcIT` échoue, la CI s'arrête avant l'image ; retirée → même suite verte.
- Captures : build rouge (migration en cause) et build vert, rapports `failsafe-reports`.

### 02 · Vérifier le contrat du résultat de build
- Consommateur : `ResultatBuildConsommateurPactTest` exige `GET /builds/{n}` → `commit`, `buildNumber`, `passed`.
- Fournisseur : `ResultatBuildFournisseurPactIT` rejoue le contrat contre un fournisseur HTTP de test.
- `CONTRAT_SANS_COMMIT=true` : le fournisseur retire `commit`, la vérification échoue et aucune image
  n'est publiée. Le test métier `refuseBuildDunAutreCommit` reste à côté du contrat.
- Voie simulée : le fournisseur est un serveur de test ; Jenkins n'expose pas réellement cette route.

### 03 · Contrôler la provenance de l'image
- Image construite après `mvn clean verify`, taggée par SHA (`localhost:5000/code212-projets:<sha12>`),
  publiée dans le registre de TP ; digest relevé après le push (`target/image.env`).
- SBOM CycloneDX (`target/sbom.json`) : JAR et dépendances Maven d'exécution, hors image de base.
- Variante documentée de l'attestation : manifeste de provenance (`target/provenance.json`) qui lie
  commit, build, digest, empreinte du JAR et du SBOM, archivé avec empreinte par le job de confiance
  (signé HMAC si le credential `code212-provenance` existe).
- `verifier-digest.sh` refuse une image candidate dont le digest diffère (paramètre `IMAGE_CANDIDATE`).
- Exemple réel : build #1, digest `sha256:f47be9f71a52b3af6be999eb3f7e8f9e7c920704be29f9173038f617fef21338`.

### 04 · Déployer et restaurer avec GitOps (mode sans cluster)
- Configuration de recette déclarée par digest dans `deploy/recette/` (Kustomize), modifiée par
  `gitops-maj-digest.sh` seulement après le contrôle du digest et l'autorisation de l'encadrant.
- `recette-locale.sh` lance l'image déclarée dans Git, relève la révision de configuration, l'image
  réellement lancée et `/health` ; échec si l'image diffère du digest approuvé.
- Retour arrière : `git revert` du commit de digest puis `RECETTE_DEPUIS_GIT=true`.
- Non exécuté : Argo CD (`argocd/application.yaml` fourni). Exécuté à la place : recette locale + diff.

### 05 · Bloquer une version dégradée (simulation)
- Deux conteneurs de la même image sous la même charge ; candidate ralentie par `DELAI_MS`.
- Métrique : latence p95 de `GET /api/soumissions` ; seuil p95 ≤ 150 ms ; 200 requêtes minimum.
- 250 ms → interruption, la stable reste accessible ; 0 ms → promotion. Décision identifiée comme simulée.
- Référence cluster non exécutée : `deploy/rollout/` (Argo Rollouts + analyse Prometheus).

### 06 · Observer et mesurer
- `MesureLivraison` sur `mesures/evenements-exemple.csv` : V2 = 13 min, V1 et V3 exclues
  (le CSV d'exemple n'était pas joint à l'énoncé : il est reconstitué pour respecter cette valeur).
- Export des événements réels : interface (CSV) et `target/mesures/evenements-run.csv` de chaque build,
  où commit, build et déploiement partagent la même révision.
- Comparaison avant/après : `CACHE_MAVEN=froid` puis `chaud`, taille des échantillons et limites indiquées.

## 4. Ce qui est exécuté, ce qui est simulé

| Élément | Mode |
|---|---|
| Tests, PostgreSQL, Pact, image, digest, SBOM, provenance, recette, mesures | exécuté |
| Attestation OCI | remplacée par le manifeste de provenance (variante autorisée) |
| Argo CD, Argo Rollouts, Prometheus | non exécutés (mode sans cluster), manifestes fournis |

## 5. Reproduire

Voir `README.md` et `docs/GUIDE-DEMONSTRATION.md`.
