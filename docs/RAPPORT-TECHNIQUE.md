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

## 2. Parcours réel V1 → V2 → V3 (exécution du 26/12/2026)

Plateforme réinitialisée (base vide), puis chaque version est un commit poussé sur `main`, soumise
sur la plateforme avec son SHA exact avant que Jenkins ne la construise.

| Version | Commit | Build | Résultat Jenkins | État sur la plateforme |
|---|---|---|---|---|
| V1 (régression sur les créneaux adjacents) | `2f58aa0` | #9 | FAILURE : `creneauxAdjacentsSontAutorises` (26 tests, 1 erreur) | TO_FIX |
| V2 (correction) | `78b8500` | #10 | SUCCESS : digest `sha256:2d854432…bd60` autorisé, recette OK | VERIFIED → DEPLOYING → READY, label « Code 212 Ready » |
| V3 (route de santé renommée en `/sante`) | `8129694` | #12 | build vert, digest `sha256:1387f6e0…312a` autorisé, recette en échec (`/health` KO) | DEPLOY_FAILED |

Délai mesuré pour V2 : commit 20:35:47Z → recette OK 20:39:50Z, soit **4 min** (build #10, `run.md`).

Barrière de recette : le build attend sur l'étape « Autorisation de l'encadrant » que le digest
qu'il a construit soit autorisé sur la plateforme (`GET /api/approbations/{digest}`) ; un digest non
autorisé ne part jamais en recette, même s'il est déclaré dans Git.

> Honnêteté sur les rôles : pendant cette exécution, l'autorisation de l'encadrant et l'attribution
> du label par le validateur ont été faites par les scripts `outils/demo.ps1` (étapes
> `approuver-V2/V3`, `label-V2`), qui lisent le digest dans le manifeste de provenance archivé par
> Jenkins. Le jour de la démonstration, ces deux actions se font dans l'interface de la plateforme.

Depuis, la plateforme sépare trois acteurs, chacun avec sa propre preuve : l'équipe (session
`@uca.ac.ma`) dépose, Jenkins (clé `X-Cle-Api`, credential `code212-plateforme`) publie le build,
l'image attestée et la recette, l'encadrant (session `@uca.ma`, qui valide aussi) autorise et
labellise dans son espace. Aucune preuve n'en remplace une autre : la clé de Jenkins ne peut ni
déposer, ni autoriser, ni labelliser. Le serveur le vérifie même pour un appel direct à l'API
(401, 403 ou 503 sans clé configurée) et garde l'acteur de chaque événement (migration V4).
L'encadrant n'autorise plus un digest saisi à la main : il autorise l'image que Jenkins a attestée
pour le build validé (`POST …/image` après le contrôle du digest), et la barrière vérifie que ce
digest est autorisé pour cette révision précise. `outils/demo.ps1` ne joue plus aucun acteur : il
ouvre la bonne page et attend l'action. Tests : `ServiceSoumissionsTest`, `SecuriteServeurTest`,
`ConnexionGoogleTest`, `ServiceComptesTest`, `DepotJdbcIT`, `DepotUtilisateursJdbcIT`.

Captures : Stage View #9, #10, #12 · page de la plateforme avec V1, V2, V3 · Product Label de V2.

## 3. Chantiers (builds réels)

### 01 · Persister et tester avec PostgreSQL
- Migrations Flyway `V1__creer_soumissions.sql`, `V2__creer_evenements.sql` ; dépôt `DepotJdbc`.
- `DepotJdbcIT` (Failsafe) démarre un PostgreSQL 16 éphémère par Testcontainers : persistance de SHA,
  statut, build et digest ; V1 et V2 séparées ; unicité ; rejet d'un build d'un autre SHA ; idempotence.
- **Build #16** (`be81773`) : migration `V3__migration_defectueuse.sql` ajoutée → `DepotJdbcIT` 4 erreurs
  sur 4, la CI s'arrête avant l'image. **Build #17** (`e741e94`) : migration retirée → vert, recette OK.

### 02 · Vérifier le contrat du résultat de build
- Consommateur : `ResultatBuildConsommateurPactTest` exige `GET /builds/{n}` → `commit`, `buildNumber`, `passed`.
- Fournisseur : `ResultatBuildFournisseurPactIT` rejoue le contrat contre un fournisseur HTTP de test.
- **Build #18** (`9ff5979`, `CONTRAT_SANS_COMMIT=true`) : « has a matching body (FAILED) », 1 échec,
  aucune image publiée. **Build #19** (`4c52a51`) : contrat respecté, vert.
- Voie simulée : le fournisseur est un serveur de test ; Jenkins n'expose pas réellement cette route.

### 03 · Contrôler la provenance de l'image
- Image taggée par SHA, publiée dans le registre de TP (`localhost:5000`), digest relevé après le push.
- SBOM CycloneDX (`target/sbom.json`) et manifeste de provenance (`target/provenance.json`) archivés
  avec empreinte : commit, build, digest, empreintes du JAR et du SBOM.
- **Build #20** (`c99e6c3`) : image candidate = image de V2 (`…@sha256:2d854432…`) → **REFUSÉ** : le digest
  ne correspond pas à celui du build. **Build #21** (`0bc56e5`) : image construite → **ACCEPTÉ**.

### 04 · Déployer et restaurer avec GitOps (mode sans cluster)
- **Build #11** (`9827534`) : `deploy/recette/` déclare le digest de V2 → recette depuis Git OK.
- **Build #13** (`cc72ea6`) : Git déclare le digest de V3 → recette en échec (`/health` KO).
- **Retour arrière** : `git revert` du commit de V3 (`935d85e`, build #14) puis commit de
  réconciliation `3a33b4c` (**build #15**) qui garde la recette pilotée par Git : la recette relance
  le digest de V2, `/health` OK. (Le script de démo fait désormais revert + réconciliation en un seul commit.)
- Non exécuté : Argo CD (`argocd/application.yaml` fourni). Exécuté à la place : recette locale + diff.

### 05 · Bloquer une version dégradée (simulation)
- Deux conteneurs de la même image, 200 requêtes chacun, métrique p95 de `GET /api/soumissions`, seuil 150 ms.

| Build | Délai candidate | p95 stable | p95 candidate | Décision |
|---|---|---|---|---|
| #11 | 0 ms | 13,0 ms | 10,2 ms | PROMOTION |
| #10 | 250 ms | 13,8 ms | 270,4 ms | INTERRUPTION, la stable reste accessible |
| #25 | 250 ms | 12,7 ms | 272,7 ms | INTERRUPTION, la stable reste accessible |

- Décision identifiée comme simulée ; référence cluster non exécutée : `deploy/rollout/`.

### 06 · Observer et mesurer
- `MesureLivraison` sur `mesures/evenements-exemple.csv` : V2 = 13 min, V1 et V3 exclues
  (le CSV d'exemple n'était pas joint à l'énoncé : il est reconstitué pour respecter cette valeur).
- Événements réels exportés à chaque build (`target/mesures/evenements-run.csv`).
- Amélioration testée : cache Maven conservé entre builds. Mesure : durée de l'étape « 01-02 Build,
  tests et contrats » (`target/mesures/run.csv`).

| Run | Build | Cache | Durée (s) |
|---|---|---|---|
| avant 1 | #22 (`4426e37`) | froid | 297 |
| avant 2 | #23 (`dd78d60`) | froid | 363 |
| après 1 | #24 (`241a213`) | chaud | 24 |
| après 2 | #25 (`992a0d0`) | chaud | 24 |

Moyenne avant 330 s, après 24 s : **−93 %**. Limites : 2 runs par phase seulement, même machine,
le run froid dépend du réseau vers Maven Central (écart de 66 s entre les deux runs froids).

## 4. Ce qui est exécuté, ce qui est simulé

| Élément | Mode |
|---|---|
| Tests, PostgreSQL, Pact, image, digest, SBOM, provenance, recette, mesures | exécuté |
| Attestation OCI | remplacée par le manifeste de provenance (variante autorisée) |
| Argo CD, Argo Rollouts, Prometheus | non exécutés (mode sans cluster), manifestes fournis |

## 5. Reproduire

Voir `README.md` et `docs/GUIDE-DEMONSTRATION.md`.
