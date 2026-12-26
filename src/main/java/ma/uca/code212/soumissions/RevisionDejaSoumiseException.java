package ma.uca.code212.soumissions;

/** Levée quand un même projet soumet deux fois la même révision. */
public class RevisionDejaSoumiseException extends RuntimeException {
    public RevisionDejaSoumiseException(String projet, String revision) {
        super("La révision " + revision + " du projet " + projet + " est déjà soumise");
    }
}
