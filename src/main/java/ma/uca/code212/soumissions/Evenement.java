package ma.uca.code212.soumissions;

import java.time.Instant;

/**
 * Trace d'une transition : tous les événements d'une version partagent la même révision Git.
 *
 * @param acteur qui a fait l'action : l'adresse de l'équipe ou de l'encadrant, ou « jenkins »
 *               (nul pour un événement antérieur aux comptes)
 */
public record Evenement(Instant horodatage, long soumissionId, String projet, String version,
                        String revision, TypeEvenement type, Integer build, String digest,
                        String detail, String acteur) {
}
