package com.chat.server;

import org.glassfish.grizzly.http.server.HttpServer;
import org.glassfish.jersey.grizzly2.httpserver.GrizzlyHttpServerFactory;
import org.glassfish.jersey.jackson.JacksonFeature;
import org.glassfish.jersey.server.ResourceConfig;

import java.net.URI;

/**
 * Serveur REST de la salle de discussion.
 * Equivalent de ChatServer des projets RMI / XML-RPC / SOAP :
 * démarre un serveur HTTP Grizzly hébergeant les ressources JAX-RS
 * sur http://localhost:8080/api.
 */
public class ChatServer {

    private static final int PORT = 8080;
    private static final String BASE_PATH = "/api";
    private static final URI BASE_URI = URI.create("http://0.0.0.0:" + PORT + BASE_PATH + "/");
    private static final String PUBLISHED_URL = "http://localhost:" + PORT + BASE_PATH;

    public static void main(String[] args) {
        try {
            System.out.println("Démarrage du serveur de chat REST...");

            ResourceConfig config = new ResourceConfig()
                    .packages("com.chat.server")
                    .register(JacksonFeature.class);

            HttpServer server = GrizzlyHttpServerFactory.createHttpServer(BASE_URI, config);

            System.out.println("Serveur de chat REST démarré avec succès !");
            System.out.println("Port: " + PORT);
            System.out.println("Base URL: " + PUBLISHED_URL);
            System.out.println("Endpoints :");
            System.out.println("  POST   " + PUBLISHED_URL + "/chatroom/subscribe?pseudo=<p>");
            System.out.println("  POST   " + PUBLISHED_URL + "/chatroom/unsubscribe?pseudo=<p>");
            System.out.println("  POST   " + PUBLISHED_URL + "/chatroom/messages       (JSON)");
            System.out.println("  GET    " + PUBLISHED_URL + "/chatroom/messages?since=N  (long-poll)");
            System.out.println("  GET    " + PUBLISHED_URL + "/chatroom/users/count");
            System.out.println("En attente de connexions...");
            System.out.println("Appuyez sur Ctrl+C pour arrêter le serveur.");

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("\nArrêt du serveur...");
                server.shutdownNow();
            }));

            Thread.currentThread().join();

        } catch (Exception e) {
            System.err.println("Erreur lors du démarrage du serveur: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}
