// Code 212 Projets · du commit Git au Product Label
// Chantiers : 01 PostgreSQL/Flyway/Testcontainers · 02 Pact · 03 image, digest, SBOM, provenance
//             04 GitOps (mode sans cluster) · 05 version dégradée (simulation) · 06 mesures
//
// Chaque étape publie son résultat sur la plateforme, qui retrouve la soumission par son SHA.
// Jenkins s'y authentifie avec sa clé (credential « code212-plateforme ») : build, image attestée, recette.
// Barrière de recette : seule l'image attestée de ce build, autorisée par l'encadrant, est déployée.
// Les démonstrations sont pilotées par demo/scenario.env (versionné) ; un paramètre renseigné prime.
pipeline {
    agent any

    options {
        skipDefaultCheckout()
        timestamps()
        buildDiscarder(logRotator(numToKeepStr: '50'))
    }

    parameters {
        string(name: 'VERSION_LIVREE', defaultValue: '', description: 'Vide : fichier VERSION du dépôt')
        booleanParam(name: 'CONTRAT_SANS_COMMIT', defaultValue: false, description: '02 : le fournisseur retire le champ commit')
        string(name: 'IMAGE_CANDIDATE', defaultValue: '', description: '03 : image à promouvoir (vide = image construite)')
        booleanParam(name: 'RECETTE_DEPUIS_GIT', defaultValue: false, description: '04 : déployer le digest déclaré dans Git')
        string(name: 'DELAI_CANDIDATE_MS', defaultValue: '', description: '05 : ralentissement de la candidate en ms')
        choice(name: 'CACHE_MAVEN', choices: ['', 'chaud', 'froid'], description: '06 : cache Maven (vide = scénario)')
    }

    environment {
        REGISTRE = 'localhost:5000'
        PROJET = 'code212-projets'
        PLATEFORME_URL = 'http://host.docker.internal:8090'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                script {
                    env.GIT_COMMIT = sh(script: 'git rev-parse HEAD', returnStdout: true).trim()
                    env.VERSION = params.VERSION_LIVREE?.trim() ?: (fileExists('VERSION') ? readFile('VERSION').trim() : 'socle')
                    def sc = lireScenario('demo/scenario.env')
                    env.CONTRAT_SANS_COMMIT = (params.CONTRAT_SANS_COMMIT || sc.CONTRAT_SANS_COMMIT == 'true') ? 'true' : 'false'
                    env.IMAGE_CANDIDATE = params.IMAGE_CANDIDATE?.trim() ?: (sc.IMAGE_CANDIDATE ?: '')
                    env.RECETTE_DEPUIS_GIT = (params.RECETTE_DEPUIS_GIT || sc.RECETTE_DEPUIS_GIT == 'true') ? 'true' : 'false'
                    env.DELAI_CANDIDATE_MS = params.DELAI_CANDIDATE_MS?.trim() ?: (sc.DELAI_CANDIDATE_MS ?: '250')
                    env.CACHE_MAVEN = params.CACHE_MAVEN ?: (sc.CACHE_MAVEN ?: 'chaud')
                    // Seule une révision soumise sur la plateforme peut partir en recette
                    env.SOUMISE = sh(script: 'curl -fsS -m 10 -o /dev/null "$PLATEFORME_URL/api/projets/$PROJET/revisions/$GIT_COMMIT"',
                        returnStatus: true) == 0 ? 'true' : 'false'
                    currentBuild.description = "${env.VERSION} · ${env.GIT_COMMIT.take(12)}" + (env.SOUMISE == 'true' ? ' · soumise' : '')
                }
                sh '''
                    rm -rf mesures-run
                    echo "Révision $GIT_COMMIT · version $VERSION · soumise sur la plateforme : $SOUMISE"
                    echo "Scénario : contrat sans commit=$CONTRAT_SANS_COMMIT · image candidate=${IMAGE_CANDIDATE:-construite} · recette depuis Git=$RECETTE_DEPUIS_GIT · délai candidate=${DELAI_CANDIDATE_MS} ms · cache=$CACHE_MAVEN"
                    bash scripts/evenements-run.sh "$VERSION" COMMIT
                '''
            }
        }

        stage('Prérequis') {
            steps {
                sh 'java -version && mvn -v && docker version --format "Docker {{.Server.Version}}"'
            }
        }

        stage('01-02 · Build, tests et contrats') {
            steps {
                script {
                    def depot = ''
                    if (env.CACHE_MAVEN == 'froid') {
                        sh 'rm -rf "$WORKSPACE/.m2-froid"'
                        depot = "-Dmaven.repo.local=${env.WORKSPACE}/.m2-froid"
                    }
                    long debut = System.currentTimeMillis()
                    try {
                        // surefire : tests unitaires + contrat consommateur (génère target/pacts)
                        // failsafe : PostgreSQL éphémère (Testcontainers) + vérification Pact fournisseur
                        sh "mvn -B clean verify -Dcontrat.sans.commit=${env.CONTRAT_SANS_COMMIT} ${depot}"
                    } finally {
                        long duree = (System.currentTimeMillis() - debut).intdiv(1000)
                        def phase = env.CACHE_MAVEN == 'froid' ? 'avant' : 'apres'
                        sh """
                            mkdir -p target/mesures
                            echo "run,phase,build,duree_secondes,cache" > target/mesures/run.csv
                            echo "${env.BUILD_NUMBER},${phase},${env.BUILD_NUMBER},${duree},${env.CACHE_MAVEN}" >> target/mesures/run.csv
                        """
                    }
                }
            }
            post {
                always {
                    junit testResults: 'target/surefire-reports/TEST-*.xml, target/failsafe-reports/TEST-*.xml', allowEmptyResults: true
                    archiveArtifacts artifacts: 'target/pacts/**, target/reports/pact/**, target/mesures/run.csv', allowEmptyArchive: true
                }
                success {
                    sh 'bash scripts/evenements-run.sh "$VERSION" BUILD_OK'
                    script { avecCleApi { sh 'bash scripts/plateforme.sh build "{\\"commit\\":\\"$GIT_COMMIT\\",\\"buildNumber\\":$BUILD_NUMBER,\\"passed\\":true}"' } }
                    recordCoverage(tools: [[parser: 'JACOCO', pattern: 'target/site/jacoco/jacoco.xml']],
                        sourceDirectories: [[path: 'src/main/java']])
                }
                failure {
                    sh 'bash scripts/evenements-run.sh "$VERSION" BUILD_ECHEC || true'
                    script { avecCleApi { sh 'bash scripts/plateforme.sh build "{\\"commit\\":\\"$GIT_COMMIT\\",\\"buildNumber\\":$BUILD_NUMBER,\\"passed\\":false}"' } }
                    echo 'Build ou contrat en échec : la promotion est bloquée.'
                }
            }
        }

        stage('03 · Image, digest et SBOM') {
            steps {
                sh 'bash scripts/image-publier.sh'
                archiveArtifacts artifacts: 'target/sbom.json, target/sbom.xml, target/image.env', fingerprint: true
                script {
                    env.DIGEST_CONSTRUIT = sh(script: '. target/image.env && echo $DIGEST', returnStdout: true).trim()
                }
            }
        }

        stage('03 · Provenance') {
            steps {
                script { avecCleDeProvenance { sh 'bash scripts/provenance.sh' } }
                archiveArtifacts artifacts: 'target/provenance.json*', fingerprint: true
            }
        }

        stage('03 · Contrôle du digest avant promotion') {
            steps {
                script { avecCleDeProvenance { sh 'bash scripts/verifier-digest.sh $IMAGE_CANDIDATE' } }
            }
            post {
                always { archiveArtifacts artifacts: 'target/controle-digest.txt', allowEmptyArchive: true }
                // Seule l'image dont le digest vient d'être contrôlé est attestée sur la plateforme
                success {
                    script { avecCleApi { sh 'bash scripts/plateforme.sh image "{\\"digest\\":\\"$DIGEST_CONSTRUIT\\",\\"buildNumber\\":$BUILD_NUMBER}"' } }
                }
            }
        }

        stage('Autorisation de l\'encadrant') {
            when { expression { env.SOUMISE == 'true' && env.RECETTE_DEPUIS_GIT != 'true' } }
            steps {
                echo "En attente de l'autorisation du digest ${env.DIGEST_CONSTRUIT} sur la plateforme (${env.PLATEFORME_URL})"
                script {
                    // waitUntil attend une expression booléenne : en déclaratif, elle doit être dans un bloc script.
                    timeout(time: 30, unit: 'MINUTES') {
                        waitUntil(initialRecurrencePeriod: 10000, quiet: true) {
                            return sh(script: 'bash scripts/approbation.sh attendre "$DIGEST_CONSTRUIT" "$GIT_COMMIT"', returnStatus: true) == 0
                        }
                    }
                }
                // L'image autorisée doit être celle de cette révision, pas celle d'une autre version
                sh 'bash scripts/approbation.sh exiger "$DIGEST_CONSTRUIT" "$GIT_COMMIT"'
                sh 'bash scripts/evenements-run.sh "$VERSION" APPROBATION "$DIGEST_CONSTRUIT"'
            }
        }

        stage('04 · GitOps : configuration de recette') {
            when { expression { env.SOUMISE == 'true' || env.RECETTE_DEPUIS_GIT == 'true' } }
            steps {
                script {
                    if (env.RECETTE_DEPUIS_GIT != 'true') {
                        sh 'bash scripts/gitops-maj-digest.sh "$DIGEST_CONSTRUIT"'
                    }
                    env.DIGEST_DECLARE = sh(script: "sed -n -E 's/^\\s*digest: (sha256:[0-9a-f]{64}).*/\\1/p' deploy/recette/kustomization.yaml",
                        returnStdout: true).trim()
                    echo "Digest déclaré pour la recette : ${env.DIGEST_DECLARE}"
                }
                // Barrière : même déclaré dans Git, un digest non autorisé ne part pas en recette
                sh 'bash scripts/approbation.sh exiger "$DIGEST_DECLARE"'
                archiveArtifacts artifacts: 'target/gitops/recette.patch', allowEmptyArchive: true
            }
        }

        stage('04 · Recette (mode sans cluster)') {
            when { expression { env.SOUMISE == 'true' || env.RECETTE_DEPUIS_GIT == 'true' } }
            steps {
                sh 'DIGEST_APPROUVE="$DIGEST_DECLARE" bash scripts/recette-locale.sh'
            }
            post {
                success {
                    sh 'bash scripts/evenements-run.sh "$VERSION" RECETTE_OK "$DIGEST_DECLARE"'
                }
                failure {
                    sh 'bash scripts/evenements-run.sh "$VERSION" RECETTE_ECHEC "$DIGEST_DECLARE" || true'
                }
                always {
                    script {
                        avecCleApi {
                            sh '''
                                OBSERVE="$(cat target/recette/digest-observe.txt 2>/dev/null || echo inconnu)"
                                SANTE=false; [ "$(cat target/recette/sante.txt 2>/dev/null)" = "OK" ] && SANTE=true
                                bash scripts/plateforme.sh recette "{\\"digestObserve\\":\\"$OBSERVE\\",\\"santeOk\\":$SANTE}"
                            '''
                        }
                    }
                    archiveArtifacts artifacts: 'target/recette/**', allowEmptyArchive: true
                }
            }
        }

        stage('05 · Version dégradée (simulation)') {
            when { expression { env.SOUMISE == 'true' || env.RECETTE_DEPUIS_GIT == 'true' } }
            steps {
                sh 'bash scripts/canary-comparer.sh "$DIGEST_DECLARE"'
            }
            post {
                always { archiveArtifacts artifacts: 'target/canary/**', allowEmptyArchive: true }
            }
        }

        stage('06 · Mesures de livraison') {
            steps {
                sh '''
                    CP="target/code212-projets.jar:target/lib/*"
                    java -cp "$CP" ma.uca.code212.mesure.MesureLivraison mesures/evenements-exemple.csv | tee target/mesures/exemple.md
                    java -cp "$CP" ma.uca.code212.mesure.MesureLivraison mesures-run/evenements-run.csv | tee target/mesures/run.md
                    cp mesures-run/evenements-run.csv target/mesures/
                '''
            }
        }
    }

    post {
        always {
            archiveArtifacts artifacts: 'target/mesures/**, mesures-run/**', allowEmptyArchive: true
            echo "Résultat : ${currentBuild.currentResult} · ${env.VERSION} · ${env.GIT_COMMIT}"
        }
    }
}

// Lit demo/scenario.env (CLE=valeur, # pour les commentaires) ; fichier absent : scénario vide.
def lireScenario(String chemin) {
    def valeurs = [:]
    if (!fileExists(chemin)) {
        return valeurs
    }
    for (String ligne : readFile(chemin).split('\n')) {
        def texte = ligne.trim()
        if (texte && !texte.startsWith('#') && texte.contains('=')) {
            def morceaux = texte.split('=', 2)
            valeurs[morceaux[0].trim()] = morceaux.length > 1 ? morceaux[1].trim() : ''
        }
    }
    return valeurs
}

// La clé de signature de la provenance est un credential Jenkins (Secret text « code212-provenance »).
// S'il n'existe pas, la provenance est produite avec une simple empreinte SHA-256.
def avecCleDeProvenance(Closure corps) {
    boolean cle = true
    try {
        withCredentials([string(credentialsId: 'code212-provenance', variable: 'PROVENANCE_CLE')]) { }
    } catch (err) {
        cle = false
    }
    if (cle) {
        withCredentials([string(credentialsId: 'code212-provenance', variable: 'PROVENANCE_CLE')]) { corps() }
    } else {
        echo 'Credential code212-provenance absent : provenance non signée'
        corps()
    }
}

// Clé d'API de la plateforme : credential Jenkins (Secret text « code212-plateforme »), exposé à
// scripts/plateforme.sh sous le nom CLE_API_JENKINS et masqué dans les journaux. S'il manque, la
// plateforme refuse les résultats (401) et le pipeline le signale sans s'arrêter.
def avecCleApi(Closure corps) {
    boolean cle = true
    try {
        withCredentials([string(credentialsId: 'code212-plateforme', variable: 'CLE_API_JENKINS')]) { }
    } catch (err) {
        cle = false
    }
    if (cle) {
        withCredentials([string(credentialsId: 'code212-plateforme', variable: 'CLE_API_JENKINS')]) { corps() }
    } else {
        echo 'Credential code212-plateforme absent : la plateforme refusera ce résultat (README, « Clé de Jenkins »)'
        corps()
    }
}
