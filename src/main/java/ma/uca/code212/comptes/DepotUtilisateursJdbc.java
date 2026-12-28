package ma.uca.code212.comptes;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import ma.uca.code212.StockageException;

/** Comptes dans PostgreSQL (table utilisateur, migration V3). */
public final class DepotUtilisateursJdbc implements DepotUtilisateurs {
    private static final String COLONNES = "id, email, nom, role, empreinte_mot_de_passe, cree_le";

    private final String url;
    private final String utilisateur;
    private final String motDePasse;

    public DepotUtilisateursJdbc(String url, String utilisateur, String motDePasse) {
        this.url = url;
        this.utilisateur = utilisateur;
        this.motDePasse = motDePasse;
    }

    @Override
    public Utilisateur creer(String email, String nom, Role role, String empreinte, Instant le) {
        String sql = "INSERT INTO utilisateur (email, nom, role, empreinte_mot_de_passe, cree_le) "
            + "VALUES (?, ?, ?, ?, ?) RETURNING " + COLONNES;
        try (var c = connexion(); var ps = c.prepareStatement(sql)) {
            ps.setString(1, email);
            ps.setString(2, nom);
            ps.setString(3, role.name());
            ps.setString(4, empreinte);
            ps.setTimestamp(5, Timestamp.from(le));
            try (var rs = ps.executeQuery()) {
                rs.next();
                return lire(rs);
            }
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                throw new EmailDejaUtiliseException(email);
            }
            throw new StockageException(e);
        }
    }

    @Override
    public Optional<Utilisateur> trouverParEmail(String email) {
        return un("SELECT " + COLONNES + " FROM utilisateur WHERE email = ?", ps -> ps.setString(1, email));
    }

    @Override
    public Optional<Utilisateur> trouver(long id) {
        return un("SELECT " + COLONNES + " FROM utilisateur WHERE id = ?", ps -> ps.setLong(1, id));
    }

    private interface Parametres {
        void appliquer(PreparedStatement ps) throws SQLException;
    }

    private Optional<Utilisateur> un(String sql, Parametres parametres) {
        try (var c = connexion(); var ps = c.prepareStatement(sql)) {
            parametres.appliquer(ps);
            try (var rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(lire(rs)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new StockageException(e);
        }
    }

    private static Utilisateur lire(ResultSet rs) throws SQLException {
        return new Utilisateur(rs.getLong("id"), rs.getString("email"), rs.getString("nom"),
            Role.valueOf(rs.getString("role")), rs.getString("empreinte_mot_de_passe"),
            rs.getTimestamp("cree_le").toInstant());
    }

    private Connection connexion() throws SQLException {
        return DriverManager.getConnection(url, utilisateur, motDePasse);
    }
}
