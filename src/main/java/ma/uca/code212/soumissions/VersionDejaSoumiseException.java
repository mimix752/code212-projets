package ma.uca.code212.soumissions;

/** Levée quand un projet dépose deux fois le même numéro de version (V1 et V2 restent distinctes). */
public class VersionDejaSoumiseException extends RuntimeException {
    public VersionDejaSoumiseException(String projet, String version) {
        super("La version " + version + " du projet " + projet + " est déjà soumise : choisissez un autre numéro");
    }
}
