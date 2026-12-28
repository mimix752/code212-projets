# Code 212 Projets · du dépôt Git au Product Label

Plateforme de suivi des versions soumises au Centre Code 212. Chaque soumission indique un projet et
le SHA exact d'un commit. Le pipeline Jenkins relie ce commit au résultat des tests, à l'image
réellement déployée (par son digest) et au Product Label attribué à la version.

Base : l'application Java 17 du TP Jenkins (réservation de matériel, `/health`, tests JUnit,
Jenkinsfile avec JUnit et JaCoCo), étendue avec le domaine des soumissions et les six chantiers.

## Parcours

| Acteur | Action | État |
|---|---|---|
| Équipe | soumet V1 avec le SHA du commit | `VERIFYING` |
| Jenkins | V1 échoue | `TO_FIX` |
| Équipe → Jenkins | soumet V2, les contrôles passent | `VERIFIED` |
| Jenkins | construit l'image, contrôle son digest, l'atteste sur la plateforme | `VERIFIED` |
| Encadrant | autorise l'image attestée de V2 (digest conservé) | `DEPLOYING` |
| Recette | vérifie le digest et `/health` | `READY` |
| Recette | V3 : digest différent ou service KO | `DEPLOY_FAILED` |
| Encadrant (validateur) | Product Label, uniquement sur une version `READY` | label lié au commit et au digest |

Règles appliquées par `ServiceSoumissions` : unicité projet/révision et projet/version, refus d'un
résultat de build associé à un autre SHA, répétition idempotente du même résultat, refus d'un résultat
contradictoire, autorisation limitée à l'image attestée (détail dans « Site et comptes »).

## Prérequis réellement utilisés

- Java 17+ et Maven 3.9 (Windows et agent Jenkins)
- Docker Desktop (Testcontainers, image, recette locale)
- Jenkins en conteneur (`jenkins`, port 8081) avec accès au démon Docker
- Registre OCI de TP local : `registry:2` sur `localhost:5000`
- **Mode sans cluster** pour les chantiers 04 et 05 (autorisé par l'énoncé)

## Lancer en local

```sh
mvn -B clean verify                       # tests unitaires, Pact, PostgreSQL éphémère
java -jar target/code212-projets.jar 8080 # mémoire ; interface sur http://127.0.0.1:8080
docker compose up --build                 # avec PostgreSQL ; interface sur http://localhost:8090
```

Routes : `/` (présentation publique), `/health`, `/version`, `/api/soumissions`, `/api/evenements(.csv)`,
`/api/metriques`, `/auth/…`, et les routes du TP `/materiels`, `/reservations`.

## Site et comptes

| Page | Accès |
|---|---|
| `/` présentation, `/connexion.html` (se connecter ou s'inscrire, Google) | public |
| `/accueil.html`, `/versions.html`, `/version.html?id=…`, `/mesures.html` | connecté |
| `/encadrant.html` (autoriser une image, attribuer le label) | encadrant |

Trois acteurs, chacun avec sa propre preuve. Aucune preuve n'en remplace une autre :

| Acteur | Preuve | Actions permises |
|---|---|---|
| Équipe | session d'un compte `@uca.ac.ma` | déposer une version (SHA complet) |
| Jenkins | en-tête `X-Cle-Api` = `CLE_API_JENKINS` | publier le build, l'image attestée, la recette |
| Encadrant (aussi validateur) | session d'un compte `@uca.ma` | autoriser l'image attestée, attribuer le Product Label |

Sans preuve : 401. Avec une preuve qui n'a pas ce droit (une équipe qui autorise, la clé de Jenkins
qui labellise, une session qui publie un build) : 403 ou 401. Sans `CLE_API_JENKINS` configurée,
aucun résultat de Jenkins n'est accepté (503). Les lectures de l'API restent ouvertes (barrière de
recette, canary). Chaque événement garde son acteur : adresse de l'équipe ou de l'encadrant, ou
`jenkins` (migration V4).

Le rôle vient du domaine de l'adresse : personne ne le choisit. La plateforme n'envoie pas de
courriel de vérification, donc un compte encadrant avec mot de passe n'est accepté que pour une
adresse déclarée par le labo (`ENCADRANTS`). Avec Google, l'adresse est vérifiée par Google ; si
`ENCADRANTS` est renseignée, elle s'applique aussi. Les mots de passe sont stockés en empreinte
PBKDF2 salée (table `utilisateur`, migration V3), la session est un cookie `HttpOnly` de 8 h, cinq
échecs en dix minutes bloquent une adresse.

Règles métier vérifiées par `ServiceSoumissions`, testées dans `ServiceSoumissionsTest` :

- une révision (SHA complet de 40 caractères) et un numéro de version ne sont soumis qu'une fois par projet ;
- un build ne concerne que le SHA soumis, et un numéro de build n'appartient qu'à une révision ;
- l'encadrant n'autorise que l'image attestée par Jenkins pour ce build (étape 03), et un digest
  n'est autorisé que pour une seule version ;
- la recette compare le digest lancé au digest autorisé ; le label n'est attribué qu'à une version
  READY, une seule fois.

Configuration dans `.env`, jamais commité (voir `.env.exemple`) :

- `CLE_API_JENKINS` : clé de Jenkins. La même valeur est enregistrée dans Jenkins comme credential
  « Secret text » `code212-plateforme` ; le Jenkinsfile la passe à `scripts/plateforme.sh`
  (fonction `avecCleApi`), masquée dans les journaux. **Clé de Jenkins** : sur le poste du labo,
  `outils\cle-plateforme.ps1` (appelé par `4-lancer-plateforme.bat`) génère la clé, l'écrit dans
  `.env` et crée le credential dans le conteneur Jenkins.
- `ENCADRANTS` : adresses `@uca.ma` autorisées à créer un compte encadrant avec un mot de passe,
  séparées par des virgules.
- `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` : bouton « Continuer avec Google » (ID client OAuth
  « Application Web », redirection `http://localhost:8090/auth/google/retour`). Le compte est créé à la
  première connexion avec le rôle de son domaine. Sans ces valeurs, le bouton l'indique.

## Les six chantiers

| N° | Réalisation | Fichiers |
|---|---|---|
| 01 | Migrations Flyway, dépôt JDBC, tests sur PostgreSQL éphémère (Testcontainers, Failsafe) | `db/migration/`, `DepotJdbc`, `DepotJdbcIT`, `demo/chantier01/` |
| 02 | Contrat Pact consommateur/fournisseur du `GET /builds/{n}` (commit, buildNumber, passed) | `contrat/`, `*PactTest`, `*PactIT` |
| 03 | Image liée au commit, digest du registre, SBOM CycloneDX, manifeste de provenance, contrôle du digest | `Dockerfile`, `scripts/image-publier.sh`, `provenance.sh`, `verifier-digest.sh` |
| 04 | Configuration de recette par digest, recette locale pilotée par Git, retour arrière par `git revert` | `deploy/recette/`, `argocd/`, `scripts/gitops-maj-digest.sh`, `recette-locale.sh` |
| 05 | Stable contre candidate ralentie sous la même charge, seuil p95, décision simulée | `scripts/canary-comparer.sh`, `deploy/rollout/` |
| 06 | Délai commit → recette et fréquence, comparaison de runs avant/après | `mesure/MesureLivraison`, `mesures/`, `scripts/evenements-run.sh` |

Le pas à pas des démonstrations (V1, V2, V3, cas refusés) est dans `docs/GUIDE-DEMONSTRATION.md`.

## Ce qui est exécuté et ce qui est simulé

| Élément | Mode |
|---|---|
| Tests, PostgreSQL, Pact, image, digest, SBOM, provenance, recette locale, mesures | exécuté sur les outils du labo |
| Attestation | variante documentée : manifeste de provenance conservé par le job de confiance (signé HMAC si le credential `code212-provenance` existe) |
| Argo CD | non exécuté (sans cluster) : `argocd/application.yaml` fourni, recette locale et diff des manifestes à la place |
| Argo Rollouts / Prometheus | non exécuté (sans cluster) : comparaison de deux conteneurs, décision identifiée comme simulation |
| CSV d'exemple du chantier 06 | non fourni avec l'énoncé : `mesures/evenements-exemple.csv` est reconstitué pour que V2 prenne 13 minutes |

Les identifiants et jetons restent dans la configuration du labo (credentials Jenkins).
