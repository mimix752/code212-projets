// Code 212 Projets · du commit Git au Product Label
// Chantiers : 01 PostgreSQL/Flyway/Testcontainers · 02 Pact · 03 image, digest, SBOM, provenance
//             04 GitOps (mode sans cluster) · 05 version dégradée (simulation) · 06 mesures
// Chaque étape publie son résultat sur la plateforme, retrouvée par le SHA (scripts/plateforme.sh).
pipeline {
    agent any

    options {
        skipDefaultCheckout()
        timestamps()
        buildDiscarder(logRotator(numToKeepStr: '30'))
    }

    parameters {
        string(name: 'VERSION_LIVREE', defaultValue: '',
            description: 'Version (V1, V2, V3). Vide : lue dans le fichier VERSION du dépôt')
        booleanParam(name: 'CONTRAT_SANS_COMMIT', defaultValue: false,
            description: 'Chantier 02 : le fournisseur retire le champ commit (la vérification Pact doit échouer)')
        string(name: 'IMAGE_CANDIDATE', defaultValue: '',
            description: 'Chantier 03 : image à promouvoir (vide = image construite). Une autre image doit être refusée')
        booleanParam(name: 'DEPLOYER_RECETTE', defaultValue: true,
            description: 'Chantier 04 : autorisation de l\'encadrant puis recette locale par digest')
        booleanParam(name: 'RECETTE_DEPUIS_GIT', defaultValue: false,
            description: 'Chantier 04 : déployer le digest déclaré dans Git (deploy/recette) : révisions et retour arrière')
        string(name: 'DELAI_CANDIDATE_MS', defaultValue: '250',
            description: 'Chantier 05 : ralentissement de la candidate (0 = saine, 250 = dégradée)')
        choice(name: 'CACHE_MAVEN', choices: ['chaud', 'froid'],
            description: 'Chantier 06 : froid = dépôt Maven vidé (avant amélioration), chaud = cache conservé (après)')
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
                    currentBuild.description = "${env.VERSION} · ${env.GIT_COMMIT.take(12)}"
                }
                sh 'rm -rf mesures-run && echo "Révision $GIT_COMMIT · version $VERSION"'
                sh 'bash scripts/evenements-run.sh "$VERSION" COMMIT'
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
                    if (params.CACHE_MAVEN == 'froid') {
                        sh 'rm -rf "$WORKSPACE/.m2-froid"'
                        depot = "-Dmaven.repo.local=${env.WORKSPACE}/.m2-froid"
                    }
                    long debut = System.currentTimeMillis()
                    try {
                        // surefire : tests unitaires + contrat consommateur (génère target/pacts)
                        // failsafe : PostgreSQL éphémère (Testcontainers) + vérification Pact fournisseur
                        sh "mvn -B clean verify -Dcontrat.sans.commit=${params.CONTRAT_SANS_COMMIT} ${depot}"
                    } finally {
                        long duree = (System.currentTimeMillis() - debut).intdiv(1000)
                        def phase = params.CACHE_MAVEN == 'froid' ? 'avant' : 'apres'
                        sh """
                            mkdir -p target/mesures
                            echo "run,phase,build,duree_secondes,cache" > target/mesures/run.csv
                            echo "${env.BUILD_NUMBER},${phase},${env.BUILD_NUMBER},${duree},${params.CACHE_MAVEN}" >> target/mesures/run.csv
                        """
                    }
                }
            }
            post {
                always {
                    junit testResults: 'target/surefire-reports/TEST-*.xml, target/failsafe-reports/TEST-*.xml', allowEmptyResults: true
                    archiveArtifacts artifacts: 'target/pacts/**, target/reports/pact/**', allowEmptyArchive: true
                }
                success {
                    sh 'bash scripts/evenements-run.sh "$VERSION" BUILD_OK'
                    sh 'bash scripts/plateforme.sh build "{\\"commit\\":\\"$GIT_COMMIT\\",\\"buildNumber\\":$BUILD_NUMBER,\\"passed\\":true}"'
                    recordCoverage(tools: [[parser: 'JACOCO', pattern: 'target/site/jacoco/jacoco.xml']],
                        sourceDirectories: [[path: 'src/main/java']])
                }
                failure {
                    sh 'bash scripts/evenements-run.sh "$VERSION" BUILD_ECHEC || true'
                    sh 'bash scripts/plateforme.sh build "{\\"commit\\":\\"$GIT_COMMIT\\",\\"buildNumber\\":$BUILD_NUMBER,\\"passed\\":false}"'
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
                script { avecCleDeProvenance { sh "bash scripts/verifier-digest.sh ${params.IMAGE_CANDIDATE}" } }
            }
            post {
                always { archiveArtifacts artifacts: 'target/controle-digest.txt', allowEmptyArchive: true }
            }
        }

        stage('Autorisation de l\'encadrant') {
            when { expression { params.DEPLOYER_RECETTE } }
            steps {
                timeout(time: 30, unit: 'MINUTES') {
                    input message: "Encadrant : autoriser l'image attestée ${env.DIGEST_CONSTRUIT} (${env.VERSION}) ?",
                        ok: 'Autoriser'
                }
                sh 'bash scripts/evenements-run.sh "$VERSION" APPROBATION "$DIGEST_CONSTRUIT"'
                sh 'bash scripts/plateforme.sh approbation "{\\"digest\\":\\"$DIGEST_CONSTRUIT\\"}"'
            }
        }

        stage('04 · GitOps : configuration de recette') {
            when { expression { params.DEPLOYER_RECETTE } }
            steps {
                script {
                    if (!params.RECETTE_DEPUIS_GIT) {
                        sh 'bash scripts/gitops-maj-digest.sh "$DIGEST_CONSTRUIT"'
                    }
                    env.DIGEST_DECLARE = sh(script: "sed -n -E 's/^\\s*digest: (sha256:[0-9a-f]{64}).*/\\1/p' deploy/recette/kustomization.yaml",
                        returnStdout: true).trim()
                    echo "Digest déclaré pour la recette : ${env.DIGEST_DECLARE}"
                }
                archiveArtifacts artifacts: 'target/gitops/recette.patch', allowEmptyArchive: true
            }
        }

        stage('04 · Recette (mode sans cluster)') {
            when { expression { params.DEPLOYER_RECETTE } }
            steps {
                sh 'DIGEST_APPROUVE="$DIGEST_CONSTRUIT" bash scripts/recette-locale.sh'
            }
            post {
                success {
                    sh 'bash scripts/evenements-run.sh "$VERSION" RECETTE_OK "$DIGEST_DECLARE"'
                }
                failure {
                    sh 'bash scripts/evenements-run.sh "$VERSION" RECETTE_ECHEC "$DIGEST_DECLARE" || true'
                }
                always {
                    sh '''
                        OBSERVE="$(cat target/recette/digest-observe.txt 2>/dev/null || echo inconnu)"
                        SANTE=false; [ "$(cat target/recette/sante.txt 2>/dev/null)" = "OK" ] && SANTE=true
                        bash scripts/plateforme.sh recette "{\\"digestObserve\\":\\"$OBSERVE\\",\\"santeOk\\":$SANTE}"
                    '''
                    archiveArtifacts artifacts: 'target/recette/**', allowEmptyArchive: true
                }
            }
        }

        stage('05 · Version dégradée (simulation)') {
            when { expression { params.DEPLOYER_RECETTE } }
            steps {
                sh "DELAI_CANDIDATE_MS=${params.DELAI_CANDIDATE_MS} bash scripts/canary-comparer.sh \"\$DIGEST_DECLARE\""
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
                    java -cp "$CP" ma.uca.code212.mesure.MesureLivraison --comparer target/mesures/run.csv | tee target/mesures/comparaison-run.md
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
