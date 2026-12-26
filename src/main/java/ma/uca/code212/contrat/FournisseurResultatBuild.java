package ma.uca.code212.contrat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chantier 02 : petit fournisseur HTTP de test qui expose GET /builds/{n}.
 * La voie de production reste simulée. Avec sansCommit=true, il retire le champ commit
 * pour démontrer qu'une rupture de contrat bloque la promotion.
 */
public final class FournisseurResultatBuild implements AutoCloseable {
    private final Map<Integer, Map<String, Object>> builds = new ConcurrentHashMap<>();
    private final boolean sansCommit;
    private final HttpServer serveur;

    public FournisseurResultatBuild(int port, boolean sansCommit) throws IOException {
        this.sansCommit = sansCommit;
        this.serveur = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        serveur.createContext("/builds/", echange -> {
            try (echange) {
                String numero = echange.getRequestURI().getPath().substring("/builds/".length());
                Map<String, Object> corps = null;
                try {
                    corps = builds.get(Integer.parseInt(numero));
                } catch (NumberFormatException ignore) {
                    // corps reste null → 404
                }
                byte[] octets;
                int statut;
                if (corps == null) {
                    statut = 404;
                    octets = "{\"erreur\":\"build inconnu\"}".getBytes(StandardCharsets.UTF_8);
                } else {
                    statut = 200;
                    octets = ma.uca.code212.web.Json.MAPPER.writeValueAsBytes(corps);
                }
                echange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
                echange.sendResponseHeaders(statut, octets.length);
                echange.getResponseBody().write(octets);
            }
        });
    }

    public FournisseurResultatBuild demarrer() {
        serveur.start();
        return this;
    }

    public int port() {
        return serveur.getAddress().getPort();
    }

    public void publier(String commit, int buildNumber, boolean passed) {
        var corps = new LinkedHashMap<String, Object>();
        if (!sansCommit) {
            corps.put("commit", commit);
        }
        corps.put("buildNumber", buildNumber);
        corps.put("passed", passed);
        builds.put(buildNumber, corps);
    }

    @Override
    public void close() {
        serveur.stop(0);
    }
}
