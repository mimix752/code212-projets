package ma.uca.code212.comptes;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Inscription et connexion. Seules les adresses UCA sont acceptées et le rôle découle du domaine :
 * personne ne choisit d'être encadrant.
 *
 * <p>Comme la plateforme n'envoie pas de courriel de vérification, une adresse encadrant n'ouvre un
 * compte avec mot de passe que si le labo l'a déclarée (variable ENCADRANTS). Avec Google, c'est
 * Google qui prouve que la personne possède l'adresse ; si une liste est déclarée, elle s'applique
 * aussi.
 */
public final class ServiceComptes {
    public static final int LONGUEUR_MINIMALE = 8;
    private static final int LONGUEUR_MAXIMALE = 200;
    private static final Pattern EMAIL = Pattern.compile("[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}");
    private static final int ECHECS_MAX = 5;
    private static final Duration FENETRE = Duration.ofMinutes(10);
    /** Au-delà, les compteurs d'échecs expirés sont purgés pour borner la mémoire. */
    private static final int COMPTEURS_MAX = 10_000;
    /** Empreinte d'un mot de passe que personne ne connaît, vérifiée quand l'adresse n'existe pas. */
    private static final String LEURRE = MotsDePasse.hacher(UUID.randomUUID().toString());

    private final DepotUtilisateurs depot;
    private final Domaines domaines;
    private final Set<String> encadrantsDeclares;
    private final Clock horloge;
    private final Map<String, Deque<Instant>> echecs = new HashMap<>();

    public ServiceComptes(DepotUtilisateurs depot, Domaines domaines, Set<String> encadrantsDeclares, Clock horloge) {
        this.depot = depot;
        this.domaines = domaines;
        this.encadrantsDeclares = encadrantsDeclares.stream()
            .map(e -> e.trim().toLowerCase(Locale.ROOT)).filter(e -> !e.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
        this.horloge = horloge;
    }

    public ServiceComptes(DepotUtilisateurs depot, Domaines domaines, Set<String> encadrantsDeclares) {
        this(depot, domaines, encadrantsDeclares, Clock.systemUTC());
    }

    public Domaines domaines() {
        return domaines;
    }

    /** Vrai si au moins une adresse encadrant peut s'inscrire avec un mot de passe. */
    public boolean inscriptionEncadrantOuverte() {
        return !encadrantsDeclares.isEmpty();
    }

    public synchronized Utilisateur inscrire(String nom, String email, String motDePasse) {
        String adresse = normaliser(email);
        Role role = roleExige(adresse);
        exiger(nom != null && !nom.isBlank(), "Nom obligatoire");
        exiger(nom.trim().length() <= 120, "Nom trop long (120 caractères au plus)");
        exiger(motDePasse != null && motDePasse.length() >= LONGUEUR_MINIMALE,
            "Mot de passe trop court : " + LONGUEUR_MINIMALE + " caractères au moins");
        exiger(motDePasse.length() <= LONGUEUR_MAXIMALE, "Mot de passe trop long");
        exiger(role != Role.ENCADRANT || encadrantsDeclares.contains(adresse),
            "Cette adresse encadrant n'est pas déclarée par le labo : utilisez « Continuer avec Google », "
                + "ou demandez son ajout à la liste ENCADRANTS de la plateforme");
        return depot.creer(adresse, nom.trim(), role, MotsDePasse.hacher(motDePasse), horloge.instant());
    }

    public Utilisateur connecter(String email, String motDePasse) {
        String adresse = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        synchronized (this) {
            verifierTentatives(adresse);
        }
        var compte = depot.trouverParEmail(adresse);
        // Le hachage est calculé même sans compte, pour que la durée ne révèle pas si l'adresse existe
        String empreinte = compte.map(Utilisateur::empreinteMotDePasse).orElse(null);
        boolean ok = MotsDePasse.verifier(motDePasse, empreinte == null ? LEURRE : empreinte) && empreinte != null;
        synchronized (this) {
            if (!ok) {
                purgerSiNecessaire();
                echecs.computeIfAbsent(adresse, k -> new ArrayDeque<>()).addLast(horloge.instant());
                throw new IdentifiantsInvalidesException();
            }
            echecs.remove(adresse);
        }
        return compte.orElseThrow(IdentifiantsInvalidesException::new);
    }

    /**
     * Connexion par Google : l'adresse doit être vérifiée par Google et appartenir à un domaine UCA.
     * Le compte est créé à la première connexion, ou rejoint s'il existe déjà avec cette adresse.
     */
    public synchronized Utilisateur connecterGoogle(ProfilGoogle profil) {
        exiger(profil != null && profil.emailVerifie(), "Adresse Google non vérifiée");
        String adresse = normaliser(profil.email());
        Role role = roleExige(adresse);
        exiger(role != Role.ENCADRANT || encadrantsDeclares.isEmpty() || encadrantsDeclares.contains(adresse),
            "Cette adresse encadrant n'est pas déclarée par le labo");
        var existant = depot.trouverParEmail(adresse);
        if (existant.isPresent()) {
            return existant.get();
        }
        String nom = profil.nom() == null || profil.nom().isBlank()
            ? adresse.substring(0, adresse.indexOf('@')) : profil.nom().trim();
        return depot.creer(adresse, nom.length() > 120 ? nom.substring(0, 120) : nom, role, null, horloge.instant());
    }

    public Optional<Utilisateur> trouver(long id) {
        return depot.trouver(id);
    }

    private void verifierTentatives(String adresse) {
        var liste = echecs.get(adresse);
        if (liste == null) {
            return;
        }
        Instant limite = horloge.instant().minus(FENETRE);
        while (!liste.isEmpty() && liste.peekFirst().isBefore(limite)) {
            liste.removeFirst();
        }
        if (liste.size() >= ECHECS_MAX) {
            long minutes = Math.max(1, Duration.between(limite, liste.peekFirst()).toMinutes() + 1);
            throw new TropDeTentativesException(minutes);
        }
    }

    private void purgerSiNecessaire() {
        if (echecs.size() < COMPTEURS_MAX) {
            return;
        }
        Instant limite = horloge.instant().minus(FENETRE);
        echecs.values().removeIf(l -> l.isEmpty() || l.peekLast().isBefore(limite));
    }

    private String normaliser(String email) {
        exiger(email != null && !email.isBlank(), "Adresse e-mail obligatoire");
        String adresse = email.trim().toLowerCase(Locale.ROOT);
        exiger(adresse.length() <= 254 && EMAIL.matcher(adresse).matches(), "Adresse e-mail invalide");
        return adresse;
    }

    private Role roleExige(String adresse) {
        return domaines.roleDe(adresse).orElseThrow(() -> new IllegalArgumentException(
            "Utilisez votre adresse UCA : @" + domaines.equipe() + " pour une équipe, @"
                + domaines.encadrant() + " pour un encadrant"));
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
