package ma.uca.code212.soumissions;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import ma.uca.code212.StockageException;
import org.flywaydb.core.Flyway;

/** Chantier 01 : dépôt PostgreSQL. Le schéma est créé par les migrations Flyway de db/migration. */
public final class DepotJdbc implements DepotSoumissions {
    private static final String COLONNES = "id, projet, version, revision, soumise_le, soumise_par, statut, "
        + "build_number, build_passed, digest_atteste, digest_approuve, digest_deploye, product_label";
    private static final String VIOLATION_UNICITE = "23505";

    private final String url;
    private final String utilisateur;
    private final String motDePasse;

    public DepotJdbc(String url, String utilisateur, String motDePasse) {
        this.url = url;
        this.utilisateur = utilisateur;
        this.motDePasse = motDePasse;
    }

    /** Applique les migrations ; une migration défectueuse fait échouer le démarrage et les tests. */
    public DepotJdbc migrer() {
        Flyway.configure().dataSource(url, utilisateur, motDePasse)
            .locations("classpath:db/migration").load().migrate();
        return this;
    }

    @Override
    public Soumission creer(String projet, String version, String revision, Instant le, String par) {
        String sql = "INSERT INTO soumission (projet, version, revision, soumise_le, soumise_par, statut) "
            + "VALUES (?, ?, ?, ?, ?, ?) RETURNING " + COLONNES;
        try (var c = connexion(); var ps = c.prepareStatement(sql)) {
            ps.setString(1, projet);
            ps.setString(2, version);
            ps.setString(3, revision);
            ps.setTimestamp(4, Timestamp.from(le));
            ps.setString(5, par);
            ps.setString(6, Statut.VERIFYING.name());
            try (var rs = ps.executeQuery()) {
                rs.next();
                return lire(rs);
            }
        } catch (SQLException e) {
            if (VIOLATION_UNICITE.equals(e.getSQLState())) {
                throw new RevisionDejaSoumiseException(projet, revision);
            }
            throw new StockageException(e);
        }
    }

    @Override
    public void mettreAJour(Soumission s) {
        String sql = "UPDATE soumission SET statut = ?, build_number = ?, build_passed = ?, digest_atteste = ?, "
            + "digest_approuve = ?, digest_deploye = ?, product_label = ? WHERE id = ?";
        try (var c = connexion(); var ps = c.prepareStatement(sql)) {
            ps.setString(1, s.statut().name());
            definir(ps, 2, s.buildNumber(), Types.INTEGER);
            definir(ps, 3, s.buildPassed(), Types.BOOLEAN);
            ps.setString(4, s.digestAtteste());
            ps.setString(5, s.digestApprouve());
            ps.setString(6, s.digestDeploye());
            ps.setString(7, s.productLabel());
            ps.setLong(8, s.id());
            ps.executeUpdate();
        } catch (SQLException e) {
            if (VIOLATION_UNICITE.equals(e.getSQLState())) {
                throw new TransitionRefuseeException("Ce digest est déjà autorisé pour une autre version");
            }
            throw new StockageException(e);
        }
    }

    @Override
    public Optional<Soumission> trouver(long id) {
        return une("SELECT " + COLONNES + " FROM soumission WHERE id = ?", ps -> ps.setLong(1, id));
    }

    @Override
    public Optional<Soumission> trouverParRevision(String projet, String revision) {
        return une("SELECT " + COLONNES + " FROM soumission WHERE projet = ? AND revision = ?", ps -> {
            ps.setString(1, projet);
            ps.setString(2, revision);
        });
    }

    @Override
    public Optional<Soumission> trouverParVersion(String projet, String version) {
        return une("SELECT " + COLONNES + " FROM soumission WHERE projet = ? AND version = ? ORDER BY id LIMIT 1", ps -> {
            ps.setString(1, projet);
            ps.setString(2, version);
        });
    }

    @Override
    public Optional<Soumission> trouverParDigestApprouve(String digest) {
        return une("SELECT " + COLONNES + " FROM soumission WHERE digest_approuve = ? ORDER BY id LIMIT 1",
            ps -> ps.setString(1, digest));
    }

    @Override
    public List<Soumission> lister() {
        try (var c = connexion(); var ps = c.prepareStatement("SELECT " + COLONNES + " FROM soumission ORDER BY id");
             var rs = ps.executeQuery()) {
            var liste = new ArrayList<Soumission>();
            while (rs.next()) {
                liste.add(lire(rs));
            }
            return liste;
        } catch (SQLException e) {
            throw new StockageException(e);
        }
    }

    @Override
    public void ajouterEvenement(Evenement ev) {
        String sql = "INSERT INTO evenement (horodatage, soumission_id, projet, version, revision, type, build, digest, "
            + "detail, acteur) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (var c = connexion(); var ps = c.prepareStatement(sql)) {
            ps.setTimestamp(1, Timestamp.from(ev.horodatage()));
            ps.setLong(2, ev.soumissionId());
            ps.setString(3, ev.projet());
            ps.setString(4, ev.version());
            ps.setString(5, ev.revision());
            ps.setString(6, ev.type().name());
            definir(ps, 7, ev.build(), Types.INTEGER);
            ps.setString(8, ev.digest());
            ps.setString(9, ev.detail());
            ps.setString(10, ev.acteur());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new StockageException(e);
        }
    }

    @Override
    public List<Evenement> evenements() {
        String sql = "SELECT horodatage, soumission_id, projet, version, revision, type, build, digest, detail, acteur "
            + "FROM evenement ORDER BY id";
        try (var c = connexion(); var ps = c.prepareStatement(sql); var rs = ps.executeQuery()) {
            var liste = new ArrayList<Evenement>();
            while (rs.next()) {
                liste.add(new Evenement(rs.getTimestamp(1).toInstant(), rs.getLong(2), rs.getString(3),
                    rs.getString(4), rs.getString(5), TypeEvenement.valueOf(rs.getString(6)),
                    (Integer) rs.getObject(7), rs.getString(8), rs.getString(9), rs.getString(10)));
            }
            return liste;
        } catch (SQLException e) {
            throw new StockageException(e);
        }
    }

    private interface Parametres {
        void appliquer(PreparedStatement ps) throws SQLException;
    }

    private Optional<Soumission> une(String sql, Parametres parametres) {
        try (var c = connexion(); var ps = c.prepareStatement(sql)) {
            parametres.appliquer(ps);
            try (var rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(lire(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new StockageException(e);
        }
    }

    private static Soumission lire(ResultSet rs) throws SQLException {
        return new Soumission(rs.getLong("id"), rs.getString("projet"), rs.getString("version"),
            rs.getString("revision"), rs.getTimestamp("soumise_le").toInstant(), rs.getString("soumise_par"),
            Statut.valueOf(rs.getString("statut")), (Integer) rs.getObject("build_number"),
            (Boolean) rs.getObject("build_passed"), rs.getString("digest_atteste"), rs.getString("digest_approuve"),
            rs.getString("digest_deploye"), rs.getString("product_label"));
    }

    private static void definir(PreparedStatement ps, int index, Object valeur, int type) throws SQLException {
        if (valeur == null) {
            ps.setNull(index, type);
        } else {
            ps.setObject(index, valeur);
        }
    }

    private Connection connexion() throws SQLException {
        return DriverManager.getConnection(url, utilisateur, motDePasse);
    }
}
