package ma.uca.code212.comptes;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Empreintes de mots de passe PBKDF2-HMAC-SHA256 avec sel aléatoire.
 * Format stocké : {@code pbkdf2$<itérations>$<sel base64>$<empreinte base64>}.
 */
public final class MotsDePasse {
    private static final int ITERATIONS = 210_000;
    private static final int OCTETS_SEL = 16;
    private static final int BITS_EMPREINTE = 256;
    private static final SecureRandom HASARD = new SecureRandom();

    private MotsDePasse() {}

    public static String hacher(String motDePasse) {
        byte[] sel = new byte[OCTETS_SEL];
        HASARD.nextBytes(sel);
        return "pbkdf2$" + ITERATIONS + "$" + b64(sel) + "$" + b64(deriver(motDePasse, sel, ITERATIONS));
    }

    /** Comparaison en temps constant ; une empreinte nulle ou mal formée ne correspond à rien. */
    public static boolean verifier(String motDePasse, String empreinte) {
        if (motDePasse == null || empreinte == null) {
            return false;
        }
        String[] p = empreinte.split("\\$");
        if (p.length != 4 || !p[0].equals("pbkdf2")) {
            return false;
        }
        try {
            int iterations = Integer.parseInt(p[1]);
            byte[] sel = Base64.getDecoder().decode(p[2]);
            byte[] attendue = Base64.getDecoder().decode(p[3]);
            return MessageDigest.isEqual(attendue, deriver(motDePasse, sel, iterations));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static byte[] deriver(String motDePasse, byte[] sel, int iterations) {
        var spec = new PBEKeySpec(motDePasse.toCharArray(), sel, iterations, BITS_EMPREINTE);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 indisponible", e);
        } finally {
            spec.clearPassword();
        }
    }

    private static String b64(byte[] octets) {
        return Base64.getEncoder().withoutPadding().encodeToString(octets);
    }
}
