package ma.uca.code212.mesure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MesureLivraisonTest {

    @Test
    @DisplayName("CSV d'exemple : V2 prend 13 minutes, V1 et V3 n'entrent pas dans le délai")
    void csvExemple() throws Exception {
        var r = MesureLivraison.calculer(MesureLivraison.lire(Path.of("mesures/evenements-exemple.csv")), null, null);
        assertEquals(1, r.livraisons());
        assertEquals("V2", r.delais().get(0).version());
        assertEquals(13, r.delais().get(0).minutes());
        assertTrue(r.exclues().stream().anyMatch(v -> v.startsWith("V1")));
        assertTrue(r.exclues().stream().anyMatch(v -> v.startsWith("V3")));
    }

    @Test
    @DisplayName("Fréquence calculée sur une période explicite")
    void frequenceSurPeriode() throws Exception {
        var r = MesureLivraison.calculer(MesureLivraison.lire(Path.of("mesures/evenements-exemple.csv")),
            java.time.Instant.parse("2026-12-15T00:00:00Z"), java.time.Instant.parse("2026-12-16T00:00:00Z"));
        assertEquals(1.0, r.jours(), 1e-9);
        assertEquals(1.0, r.frequenceParJour(), 1e-9);
    }
}
