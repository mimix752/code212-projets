package ma.uca.code212.soumissions;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Résultat publié par Jenkins pour une révision (contrat du chantier 02). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ResultatBuild(String commit, int buildNumber, boolean passed) {
}
