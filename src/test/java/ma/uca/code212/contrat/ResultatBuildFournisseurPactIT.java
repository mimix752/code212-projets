package ma.uca.code212.contrat;

import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Chantier 02, côté fournisseur : rejoue le contrat généré par le consommateur contre le
 * fournisseur HTTP de test. Lancé par Jenkins avec -Dcontrat.sans.commit=true, le fournisseur
 * retire le champ commit : la vérification échoue et la promotion est bloquée.
 */
@Provider("resultat-build")
@PactFolder("target/pacts")
class ResultatBuildFournisseurPactIT {
    private static FournisseurResultatBuild fournisseur;

    @BeforeAll
    static void demarrer() throws Exception {
        boolean sansCommit = Boolean.getBoolean("contrat.sans.commit");
        fournisseur = new FournisseurResultatBuild(0, sansCommit).demarrer();
        System.out.println("Fournisseur resultat-build démarré" + (sansCommit ? " SANS le champ commit" : ""));
    }

    @AfterAll
    static void arreter() {
        fournisseur.close();
    }

    @BeforeEach
    void cible(PactVerificationContext contexte) {
        contexte.setTarget(new HttpTestTarget("127.0.0.1", fournisseur.port()));
    }

    @TestTemplate
    @ExtendWith(PactVerificationInvocationContextProvider.class)
    void verifierLeContrat(PactVerificationContext contexte) {
        contexte.verifyInteraction();
    }

    @State("le build 22 a réussi pour le commit 2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b1c")
    void buildReussi() {
        fournisseur.publier("2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b1c", 22, true);
    }
}
