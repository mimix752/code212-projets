package ma.uca.code212.contrat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import au.com.dius.pact.consumer.MockServer;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.junit5.PactConsumerTestExt;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.annotations.Pact;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Chantier 02, côté consommateur : la plateforme exige un GET /builds/{n}
 * dont la réponse contient commit, buildNumber et passed. Génère target/pacts/*.json.
 */
@ExtendWith(PactConsumerTestExt.class)
@PactTestFor(providerName = "resultat-build")
class ResultatBuildConsommateurPactTest {
    static final String COMMIT = "2b3c4d5e6f7a8b9c0d1e2f3a4b5c6d7e8f9a0b1c";

    @Pact(consumer = "plateforme-code212")
    V4Pact buildReussi(PactDslWithProvider builder) {
        return builder
            .given("le build 22 a réussi pour le commit " + COMMIT)
            .uponReceiving("une demande du résultat du build 22")
            .path("/builds/22").method("GET")
            .willRespondWith().status(200)
            .headers(java.util.Map.of("Content-Type", "application/json; charset=UTF-8"))
            .body(new PactDslJsonBody()
                .stringMatcher("commit", "[0-9a-f]{40}", COMMIT)
                .integerType("buildNumber", 22)
                .booleanType("passed", true))
            .toPact(V4Pact.class);
    }

    @Test
    void litLeResultatDuBuild(MockServer serveur) throws Exception {
        var resultat = new ClientResultatBuild(serveur.getUrl()).lire(22);
        assertEquals(COMMIT, resultat.commit());
        assertEquals(22, resultat.buildNumber());
        assertTrue(resultat.passed());
    }
}
