package ma.uca.code212.comptes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MotsDePasseEtSessionsTest {

    @Test
    @DisplayName("Deux empreintes du même mot de passe diffèrent (sel) et se vérifient toutes les deux")
    void empreintesSalees() {
        String a = MotsDePasse.hacher("secret-123");
        String b = MotsDePasse.hacher("secret-123");
        assertNotEquals(a, b);
        assertTrue(MotsDePasse.verifier("secret-123", a));
        assertTrue(MotsDePasse.verifier("secret-123", b));
        assertFalse(MotsDePasse.verifier("secret-124", a));
        assertFalse(MotsDePasse.verifier("secret-123", null));
        assertFalse(MotsDePasse.verifier("secret-123", "md5$abc"));
        assertFalse(MotsDePasse.verifier("secret-123", "pbkdf2$x$y$z"));
    }

    @Test
    @DisplayName("Une session expire après huit heures et peut être fermée")
    void sessions() {
        var horloge = new ServiceComptesTest.MutableClock(Instant.parse("2026-12-27T09:00:00Z"));
        var sessions = new Sessions(horloge);
        var u = new Utilisateur(7, "a@uca.ac.ma", "A", Role.EQUIPE, null, horloge.instant());
        String jeton = sessions.ouvrir(u);
        assertTrue(jeton.length() >= 40);
        assertEquals(Optional.of(7L), sessions.utilisateur(jeton));
        assertEquals(Optional.empty(), sessions.utilisateur("jeton-invente"));
        horloge.avancer(Duration.ofHours(8));
        assertEquals(Optional.empty(), sessions.utilisateur(jeton));
        String autre = sessions.ouvrir(u);
        sessions.fermer(autre);
        assertEquals(Optional.empty(), sessions.utilisateur(autre));
    }

    @Test
    @DisplayName("Domaines : correspondance exacte, insensible à la casse")
    void domaines() {
        var d = Domaines.parDefaut();
        assertEquals(Optional.of(Role.EQUIPE), d.roleDe("x@UCA.ac.ma"));
        assertEquals(Optional.of(Role.ENCADRANT), d.roleDe("x@uca.ma"));
        assertEquals(Optional.empty(), d.roleDe("x@a@uca.ma"));
        assertEquals(Optional.empty(), d.roleDe("@uca.ma"));
        assertEquals(Optional.empty(), d.roleDe(null));
    }
}
