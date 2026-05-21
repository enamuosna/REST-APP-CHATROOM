# ChatRoom REST

Application de chat basée sur **JAX-RS (Jersey)**, **Grizzly** (serveur HTTP
embarqué) et **JavaFX**.
Quatrième variante après les projets RMI (`CHATROOM-RMI-COMPLET`),
XML-RPC (`CHAT_XML_RPC`) et SOAP (`SOAP`) : ici la communication entre le
serveur et les clients passe par des appels HTTP REST (JSON), et la
diffusion des messages est assurée par du **long-polling**.

## Architecture

| Côté | Classe | Rôle |
| --- | --- | --- |
| Serveur | `com.chat.server.ChatServer` | Démarre Grizzly + Jersey sur `http://localhost:8080/api`. |
| Serveur | `com.chat.server.ChatRoomResource` | Ressource JAX-RS annotée `@Path("/chatroom")` exposant `subscribe`, `unsubscribe`, `messages` (POST + GET long-poll), `users/count`. |
| Serveur | `com.chat.server.ChatRoomState` | Etat thread-safe : abonnés, historique séquencé des messages, file des requêtes long-poll en attente. |
| Modèle | `com.chat.model.Message` | DTO JSON `{seq, timestamp, text}` retourné aux long-polleurs. |
| Modèle | `com.chat.model.PostRequest` | DTO JSON `{pseudo, message}` envoyé en POST par les clients. |
| Client | `com.chat.client.ChatClient` | Interface JavaFX, JAX-RS Client, thread de long-polling en arrière-plan. |

Comme HTTP/REST n'a pas de mécanisme de push natif (à la différence de RMI
qui appelle directement le stub du client), chaque client utilise un
**long-polling** : il appelle `GET /chatroom/messages?since=N` qui reste
suspendu côté serveur (`@Suspended AsyncResponse`) jusqu'à ce qu'un nouveau
message de séquence ≥ N soit diffusé, ou jusqu'au timeout (30 s).
La réponse contient la liste des nouveaux messages, le client met à jour
son curseur `since` et relance immédiatement la requête.

## Correspondance avec les projets RMI, XML-RPC et SOAP

| Projet RMI | Projet XML-RPC | Projet SOAP | Projet REST |
| --- | --- | --- | --- |
| `ChatRoom` (interface `Remote`) | Handler `ChatRoom` | `ChatRoomService` (SEI `@WebService`) | `ChatRoomResource` (`@Path("/chatroom")`) |
| `ChatUser` (interface `Remote`) | Handler `ChatUser` | `ChatUserService` (SEI `@WebService`) | Long-poll `GET /chatroom/messages?since=N` |
| `ChatRoomImpl` (UnicastRemoteObject) | `ChatRoomHandler` (POJO) | `ChatRoomServiceImpl` publié via `Endpoint.publish` | `ChatRoomResource` + `ChatRoomState` |
| `ChatUserImpl` (UnicastRemoteObject) | `ChatUserHandler` + `WebServer` local | `ChatUserServiceImpl` publié via `Endpoint.publish` local | Thread de polling JAX-RS Client côté GUI |
| Registre RMI (port 1099) | `WebServer` Apache XML-RPC (port 8080) | Endpoint JAX-WS (port 8080, `/chatroom`) | Grizzly + Jersey (port 8080, `/api`) |
| `registry.lookup` / `rebind` | `PropertyHandlerMapping.addHandler` | `Service.create` + `getPort` | `WebTarget` (Jersey Client) + `Response` |
| Callbacks RMI sur le stub | Callback XML-RPC sur le client | Callback SOAP sur le client | Long-polling HTTP côté client |

## Prérequis

- JDK 17+
- Maven 3.8+
- Connexion réseau locale (loopback)

## Lancement

### Serveur

```
start-server.bat        # Windows
./start-server.sh       # Linux / macOS
```

Ou directement :

```
mvn compile exec:java -Dexec.mainClass="com.chat.server.ChatServer"
```

Une fois démarré, l'API REST est disponible sur :
`http://localhost:8080/api/chatroom`

### Client (un par utilisateur)

```
start-client.bat        # Windows
./start-client.sh       # Linux / macOS
```

Ou :

```
mvn javafx:run
```

## Utilisation dans IntelliJ IDEA

1. `File` > `Open...` et sélectionner le dossier `REST`.
2. IntelliJ détecte automatiquement le `pom.xml` et configure le projet Maven.
3. Vérifier que le JDK 17 est sélectionné (`File` > `Project Structure` > `Project`).
4. Pour démarrer le **serveur** : clic droit sur
   `src/main/java/com/chat/server/ChatServer` > `Run 'ChatServer.main()'`.
5. Pour démarrer un **client** : clic droit sur
   `src/main/java/com/chat/client/ChatClient.ChatApplication` >
   `Run 'ChatApplication.main()'`.
   - Si JavaFX se plaint des modules, ajouter dans la config Run :
     `--module-path "<chemin-javafx-lib>" --add-modules javafx.controls,javafx.fxml`
     ou utiliser simplement la commande `mvn javafx:run` dans le terminal.
6. Lancer plusieurs clients pour discuter à plusieurs.

## Endpoints REST exposés

Base : `http://localhost:8080/api`

| Méthode | URL | Description | Réponse |
| --- | --- | --- | --- |
| `POST` | `/chatroom/subscribe?pseudo=<p>` | Abonne un utilisateur | `200` + `seq` de départ, `409` si pseudo pris |
| `POST` | `/chatroom/unsubscribe?pseudo=<p>` | Désabonne un utilisateur | `200` |
| `POST` | `/chatroom/messages` | Poste un message (body JSON `{pseudo, message}`) | `200`, `400` si non abonné |
| `GET`  | `/chatroom/messages?since=N` | **Long-poll** : retourne la liste des messages de seq ≥ N dès qu'au moins un est disponible, sinon attend jusqu'à 30 s | JSON `List<Message>` |
| `GET`  | `/chatroom/users/count` | Nombre d'utilisateurs connectés | `int` |

Schéma `Message` : `{ "seq": long, "timestamp": "HH:mm:ss", "text": string }`

### Exemples curl

```bash
# S'abonner
curl -X POST "http://localhost:8080/api/chatroom/subscribe?pseudo=alice"

# Poster un message
curl -X POST "http://localhost:8080/api/chatroom/messages" \
     -H "Content-Type: application/json" \
     -d '{"pseudo":"alice","message":"Bonjour à tous !"}'

# Long-poll des nouveaux messages depuis le seq 0
curl "http://localhost:8080/api/chatroom/messages?since=0"

# Se désabonner
curl -X POST "http://localhost:8080/api/chatroom/unsubscribe?pseudo=alice"
```

## Build d'un JAR exécutable

```
mvn clean package
```

Produit deux JAR dans `target/` :
- `chatroom-rest-server.jar`
- `chatroom-rest-client.jar`

## Notes techniques

- **Jersey 2.x** (namespace `javax.ws.rs`) sur **JDK 17**, pour rester cohérent
  avec le projet SOAP qui utilise déjà `javax.jws`.
- Le serveur HTTP embarqué est **Grizzly**, choisi via la dépendance
  `jersey-container-grizzly2-http` ; aucun conteneur de servlets externe
  n'est nécessaire.
- Le binding JSON utilise **Jackson** (`jersey-media-json-jackson`).
- L'injection de dépendances Jersey passe par **HK2**
  (`jersey-hk2`).
- La diffusion des messages est implémentée via `@Suspended AsyncResponse` :
  les requêtes `GET /chatroom/messages?since=N` sont suspendues côté serveur
  jusqu'à ce qu'un nouveau message arrive, sans bloquer un thread HTTP.
- Les messages sont **séquencés** (`seq`) afin que chaque client puisse
  reprendre exactement là où il en était, sans doublon ni perte.
