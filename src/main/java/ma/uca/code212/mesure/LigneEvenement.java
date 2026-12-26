package ma.uca.code212.mesure;

import java.time.Instant;

/** Une ligne du CSV d'événements : commit, build et déploiement partagent la même révision. */
public record LigneEvenement(Instant horodatage, String projet, String version, String revision,
                             String evenement, String build, String digest) {
}
