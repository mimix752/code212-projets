package ma.uca.code212.mesure;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Chantier 06 : délai commit → recette et fréquence de livraison, calculés à partir d'un CSV
 * d'événements (en-tête : horodatage,projet,version,revision,evenement,build,digest).
 * <p>
 * Une version est « livrée » quand elle atteint RECETTE_OK. Le délai part de l'événement COMMIT
 * de la même révision. Une version qui n'a pas passé la recette (V1 en TO_FIX, V3 en échec)
 * n'entre pas dans la mesure du délai.
 */
public final class MesureLivraison {

    /** Délai mesuré pour une version livrée. */
    public record Delai(String projet, String version, String revision, Instant commit, Instant recette) {
        public long minutes() {
            return Duration.between(commit, recette).toMinutes();
        }
    }

    /** Résultat complet, reproductible à partir du même fichier. */
    public record Resultat(List<Delai> delais, List<String> exclues, Instant debut, Instant fin,
                           int livraisons, double jours) {
        public double frequenceParJour() {
            return jours <= 0 ? 0 : livraisons / jours;
        }
    }

    private MesureLivraison() {}

    public static List<LigneEvenement> lire(Path csv) throws IOException {
        var lignes = Files.readAllLines(csv, StandardCharsets.UTF_8);
        var resultat = new ArrayList<LigneEvenement>();
        for (int i = 1; i < lignes.size(); i++) {
            String ligne = lignes.get(i).strip();
            if (ligne.isEmpty() || ligne.startsWith("#")) {
                continue;
            }
            String[] c = ligne.split(",", -1);
            if (c.length < 5) {
                throw new IllegalArgumentException("Ligne " + (i + 1) + " incomplète : " + ligne);
            }
            resultat.add(new LigneEvenement(Instant.parse(c[0].strip()), c[1].strip(), c[2].strip(),
                c[3].strip(), c[4].strip(), c.length > 5 ? c[5].strip() : "", c.length > 6 ? c[6].strip() : ""));
        }
        return resultat;
    }

    /** Calcule délais et fréquence sur la période [debut, fin] (null : bornes des données). */
    public static Resultat calculer(List<LigneEvenement> evenements, Instant debut, Instant fin) {
        Map<String, List<LigneEvenement>> parRevision = new LinkedHashMap<>();
        for (var e : evenements) {
            parRevision.computeIfAbsent(e.projet() + "@" + e.revision(), k -> new ArrayList<>()).add(e);
        }
        Instant min = evenements.stream().map(LigneEvenement::horodatage).min(Comparator.naturalOrder()).orElse(Instant.EPOCH);
        Instant max = evenements.stream().map(LigneEvenement::horodatage).max(Comparator.naturalOrder()).orElse(Instant.EPOCH);
        Instant d = debut != null ? debut : min;
        Instant f = fin != null ? fin : max;

        var delais = new ArrayList<Delai>();
        var exclues = new ArrayList<String>();
        for (var groupe : parRevision.values()) {
            var premier = groupe.get(0);
            Optional<Instant> commit = premier("COMMIT", groupe);
            Optional<Instant> recette = premier("RECETTE_OK", groupe);
            if (recette.isEmpty()) {
                String raison = groupe.stream().anyMatch(e -> e.evenement().equals("BUILD_ECHEC")) ? "build en échec (TO_FIX)"
                    : groupe.stream().anyMatch(e -> e.evenement().equals("RECETTE_ECHEC")) ? "recette en échec (DEPLOY_FAILED)"
                    : "non livrée";
                exclues.add(premier.version() + " (" + raison + ")");
            } else if (commit.isEmpty()) {
                exclues.add(premier.version() + " (pas d'événement COMMIT)");
            } else if (!recette.get().isBefore(d) && !recette.get().isAfter(f)) {
                delais.add(new Delai(premier.projet(), premier.version(), premier.revision(), commit.get(), recette.get()));
            } else {
                exclues.add(premier.version() + " (livrée hors période)");
            }
        }
        double jours = Math.max(Duration.between(d, f).toMinutes() / 1440.0, 1.0 / 1440);
        return new Resultat(delais, exclues, d, f, delais.size(), jours);
    }

    private static Optional<Instant> premier(String type, List<LigneEvenement> groupe) {
        return groupe.stream().filter(e -> e.evenement().equals(type))
            .map(LigneEvenement::horodatage).min(Comparator.naturalOrder());
    }

    public static String rapport(Resultat r) {
        var sb = new StringBuilder();
        sb.append("| Version | Révision | Commit | Recette OK | Délai (min) |\n");
        sb.append("|---|---|---|---|---|\n");
        for (var d : r.delais()) {
            sb.append("| ").append(d.version()).append(" | ").append(court(d.revision())).append(" | ")
                .append(d.commit()).append(" | ").append(d.recette()).append(" | ").append(d.minutes()).append(" |\n");
        }
        sb.append("\nPériode : ").append(r.debut()).append(" → ").append(r.fin())
            .append(String.format(Locale.ROOT, " (%.3f jour)%n", r.jours()));
        sb.append("Versions livrées : ").append(r.livraisons()).append('\n');
        sb.append(String.format(Locale.ROOT, "Fréquence : %.2f livraison(s) par jour%n", r.frequenceParJour()));
        if (!r.delais().isEmpty()) {
            double moyenne = r.delais().stream().mapToLong(Delai::minutes).average().orElse(0);
            sb.append(String.format(Locale.ROOT, "Délai moyen commit → recette : %.1f min%n", moyenne));
        }
        sb.append("Exclues du délai : ").append(r.exclues().isEmpty() ? "aucune" : String.join(", ", r.exclues())).append('\n');
        return sb.toString();
    }

    /**
     * Comparaison de runs avant/après une amélioration du pipeline.
     * CSV : run,phase,build,duree_secondes,cache (phase = avant|apres, cache = froid|chaud).
     */
    public static String comparer(Path runs) throws IOException {
        var lignes = Files.readAllLines(runs, StandardCharsets.UTF_8);
        Map<String, List<Double>> parGroupe = new TreeMap<>();
        for (int i = 1; i < lignes.size(); i++) {
            String ligne = lignes.get(i).strip();
            if (ligne.isEmpty() || ligne.startsWith("#")) {
                continue;
            }
            String[] c = ligne.split(",", -1);
            parGroupe.computeIfAbsent(c[1].strip() + " / cache " + c[4].strip(), k -> new ArrayList<>())
                .add(Double.parseDouble(c[3].strip()));
        }
        var sb = new StringBuilder("| Groupe | n | Moyenne (s) | Médiane (s) | Min | Max |\n|---|---|---|---|---|---|\n");
        for (var e : parGroupe.entrySet()) {
            var v = e.getValue().stream().sorted().toList();
            double moyenne = v.stream().mapToDouble(Double::doubleValue).average().orElse(0);
            double mediane = v.size() % 2 == 1 ? v.get(v.size() / 2) : (v.get(v.size() / 2 - 1) + v.get(v.size() / 2)) / 2;
            sb.append(String.format(Locale.ROOT, "| %s | %d | %.1f | %.1f | %.1f | %.1f |%n",
                e.getKey(), v.size(), moyenne, mediane, v.get(0), v.get(v.size() - 1)));
        }
        sb.append("\nAvec moins de 5 runs par groupe, la différence reste indicative et ne permet pas de conclusion statistique.\n");
        return sb.toString();
    }

    private static String court(String sha) {
        return sha.length() > 7 ? sha.substring(0, 7) : sha;
    }

    /**
     * Usage :
     *   java -cp code212-projets.jar:lib/* ma.uca.code212.mesure.MesureLivraison evenements.csv [debutISO finISO]
     *   java -cp ... ma.uca.code212.mesure.MesureLivraison --comparer runs.csv
     */
    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            System.err.println("Usage : MesureLivraison <evenements.csv> [debut fin] | --comparer <runs.csv>");
            System.exit(2);
        }
        if (args[0].equals("--comparer")) {
            System.out.print(comparer(Path.of(args[1])));
            return;
        }
        Instant debut = args.length > 2 ? Instant.parse(args[1]) : null;
        Instant fin = args.length > 2 ? Instant.parse(args[2]) : null;
        System.out.print(rapport(calculer(lire(Path.of(args[0])), debut, fin)));
    }
}
