package ma.uca.code212.soumissions;

import java.time.Instant;

/** Trace d'une transition : tous les événements d'une version partagent la même révision Git. */
public record Evenement(Instant horodatage, long soumissionId, String projet, String version,
                        String revision, TypeEvenement type, Integer build, String digest,
                        String detail) {
}
