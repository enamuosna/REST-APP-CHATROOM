package com.chat.client;

import com.chat.model.Message;
import com.chat.model.PostRequest;
import com.chat.model.PrivateMessageRequest;
import com.chat.model.TypingNotification;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.text.TextAlignment;
import javafx.stage.Stage;

import javax.ws.rs.client.Client;
import javax.ws.rs.client.ClientBuilder;
import javax.ws.rs.client.Entity;
import javax.ws.rs.client.WebTarget;
import javax.ws.rs.core.GenericType;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public class ChatClient {

    private static final String TITLE        = "ChatRoom REST";
    private static final String DEFAULT_HOST = "localhost";
    private static final int    DEFAULT_PORT = 8080;
    private static final String BASE_PATH    = "/api";
    private static final String GENERAL      = "Général";

    private static final String[] AVATAR_COLORS = {
            "#1565C0","#6A1B9A","#2E7D32","#BF360C","#00695C","#AD1457","#F57F17","#4527A0"
    };

    // ── Réseau ────────────────────────────────────────────────────────────────
    private String    pseudo;
    private String    host;
    private int       port;
    private Client    httpClient;
    private WebTarget chatRoom;

    private final AtomicLong    nextSeq = new AtomicLong(0);
    private final AtomicBoolean running = new AtomicBoolean(false);

    // ── Conversations (clé = GENERAL ou pseudo du contact) ───────────────────
    private final Map<String, List<BubbleEntry>> conversations = new LinkedHashMap<>();
    private final Map<String, Integer>           unreadCounts  = new HashMap<>();
    private final Map<String, String>            avatarColors  = new HashMap<>();
    private int nextColorIdx = 0;
    private String selectedContact = GENERAL;

    // ── UI ────────────────────────────────────────────────────────────────────
    private VBox       contactListBox;
    private Label      lblConvName;
    private Label      lblConvStatus;
    private StackPane  avatarHeader;
    private Label      lblAvatarHeader;
    private VBox       messageBox;
    private ScrollPane messageScroll;
    private TextField  txtInput;
    private Button     btnSend;
    private Label      lblTyping;
    private Stage      stage;

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    // ═════════════════════════════════════════════════════════════════════════
    // GUI
    // ═════════════════════════════════════════════════════════════════════════

    public void createGUI(Stage primaryStage) {
        this.stage = primaryStage;

        Label lblTitle = new Label(TITLE);
        lblTitle.setStyle("-fx-font-size:14px;-fx-font-weight:bold;-fx-text-fill:#25D366;-fx-padding:12 14 12 14;");

        contactListBox = new VBox(0);
        ScrollPane contactScroll = new ScrollPane(contactListBox);
        contactScroll.setFitToWidth(true);
        contactScroll.setStyle("-fx-background:transparent;-fx-background-color:transparent;-fx-border-color:transparent;");
        contactScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(contactScroll, Priority.ALWAYS);

        conversations.put(GENERAL, new ArrayList<>());
        addContactRow(GENERAL, "#", "#25D366", "Salle commune");

        VBox leftPanel = new VBox(0, lblTitle, new Separator(), contactScroll);
        leftPanel.setPrefWidth(210);
        leftPanel.setMinWidth(190);
        leftPanel.setMaxWidth(250);
        leftPanel.setStyle("-fx-background-color:-fx-background;-fx-border-color:#E0E0E0;-fx-border-width:0 1 0 0;");

        // En-tête de conversation
        lblAvatarHeader = new Label("#");
        lblAvatarHeader.setStyle("-fx-font-size:13px;-fx-font-weight:bold;-fx-text-fill:white;");
        avatarHeader = new StackPane(lblAvatarHeader);
        avatarHeader.setPrefSize(38, 38); avatarHeader.setMaxSize(38, 38);
        avatarHeader.setStyle("-fx-background-color:#25D366;-fx-background-radius:50%;");

        lblConvName   = new Label(GENERAL + " — Salle commune");
        lblConvName.setStyle("-fx-font-size:14px;-fx-font-weight:bold;");
        lblConvStatus = new Label("Public");
        lblConvStatus.setStyle("-fx-font-size:11px;-fx-text-fill:#888;");
        VBox convInfo = new VBox(2, lblConvName, lblConvStatus);

        HBox header = new HBox(12, avatarHeader, convInfo);
        header.setPadding(new Insets(10, 16, 10, 16));
        header.setAlignment(Pos.CENTER_LEFT);
        header.setStyle("-fx-background-color:white;-fx-border-color:#E0E0E0;-fx-border-width:0 0 1 0;");

        messageBox = new VBox(6);
        messageBox.setPadding(new Insets(12, 16, 8, 16));
        messageBox.setFillWidth(true);

        messageScroll = new ScrollPane(messageBox);
        messageScroll.setFitToWidth(true);
        messageScroll.setStyle("-fx-background:#F0F2F5;-fx-background-color:#F0F2F5;-fx-border-color:transparent;");
        messageScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(messageScroll, Priority.ALWAYS);

        lblTyping = new Label("");
        lblTyping.setStyle("-fx-font-size:11px;-fx-font-style:italic;-fx-text-fill:#777;-fx-padding:0 16 2 16;-fx-background-color:#F0F2F5;");

        txtInput = new TextField();
        txtInput.setPromptText("Message pour tout le monde…");
        txtInput.setStyle("-fx-background-radius:20px;-fx-border-radius:20px;-fx-border-color:#E0E0E0;-fx-background-color:#F5F5F5;-fx-font-size:13px;");
        txtInput.setOnAction(e -> sendMessage());
        txtInput.textProperty().addListener((obs, o, n) -> notifyTyping(!n.isEmpty()));
        HBox.setHgrow(txtInput, Priority.ALWAYS);

        btnSend = new Button("➤");
        btnSend.setStyle("-fx-background-color:#25D366;-fx-text-fill:white;-fx-font-size:14px;-fx-background-radius:50%;-fx-min-width:36px;-fx-min-height:36px;-fx-max-width:36px;-fx-max-height:36px;-fx-cursor:hand;");
        btnSend.setOnAction(e -> sendMessage());

        HBox inputBar = new HBox(8, txtInput, btnSend);
        inputBar.setPadding(new Insets(10, 14, 10, 14));
        inputBar.setAlignment(Pos.CENTER);
        inputBar.setStyle("-fx-background-color:white;-fx-border-color:#E0E0E0;-fx-border-width:1 0 0 0;");

        VBox rightPanel = new VBox(0, header, messageScroll, lblTyping, inputBar);
        VBox.setVgrow(messageScroll, Priority.ALWAYS);
        rightPanel.setStyle("-fx-background-color:#F0F2F5;");

        HBox root = new HBox(0, leftPanel, rightPanel);
        HBox.setHgrow(rightPanel, Priority.ALWAYS);

        Scene scene = new Scene(root, 820, 560);
        primaryStage.setTitle(TITLE + " — " + pseudo);
        primaryStage.setScene(scene);
        primaryStage.setOnCloseRequest(e -> { e.consume(); disconnect(); });
        primaryStage.show();

        switchConversation(GENERAL);
        txtInput.requestFocus();
    }

    // ── Lignes de contacts ────────────────────────────────────────────────────

    private void addContactRow(String name, String initials, String color, String preview) {
        Label avLbl = new Label(initials);
        avLbl.setStyle("-fx-font-size:12px;-fx-font-weight:bold;-fx-text-fill:white;");
        StackPane avatar = new StackPane(avLbl);
        avatar.setPrefSize(38, 38); avatar.setMaxSize(38, 38);
        avatar.setStyle("-fx-background-color:" + color + ";-fx-background-radius:50%;");

        Label lblName    = new Label(name);
        lblName.setStyle("-fx-font-size:13px;-fx-font-weight:bold;-fx-text-fill:#111111;");
        Label lblPreview = new Label(preview);
        lblPreview.setStyle("-fx-font-size:11px;-fx-text-fill:#888;");
        VBox nameBox = new VBox(2, lblName, lblPreview);
        HBox.setHgrow(nameBox, Priority.ALWAYS);

        Label badge = new Label("0");
        badge.setId("badge_" + name);
        badge.setStyle("-fx-background-color:#25D366;-fx-text-fill:white;-fx-font-size:10px;-fx-font-weight:bold;"
                + "-fx-background-radius:50%;-fx-min-width:18px;-fx-min-height:18px;-fx-max-width:18px;-fx-max-height:18px;-fx-alignment:center;");
        badge.setVisible(false);

        HBox row = new HBox(10, avatar, nameBox, badge);
        row.setId("row_" + name);
        row.setPadding(new Insets(10, 14, 10, 14));
        row.setAlignment(Pos.CENTER_LEFT);
        row.setStyle("-fx-background-color:transparent;-fx-cursor:hand;-fx-border-color:#F0F0F0;-fx-border-width:0 0 1 0;");

        row.setOnMouseEntered(e -> { if (!selectedContact.equals(name)) row.setStyle("-fx-background-color:#F5F5F5;-fx-cursor:hand;-fx-border-color:#F0F0F0;-fx-border-width:0 0 1 0;"); });
        row.setOnMouseExited(e  -> { if (!selectedContact.equals(name)) row.setStyle("-fx-background-color:transparent;-fx-cursor:hand;-fx-border-color:#F0F0F0;-fx-border-width:0 0 1 0;"); });
        row.setOnMouseClicked(e -> switchConversation(name));

        contactListBox.getChildren().add(row);
    }

    private void switchConversation(String contactName) {
        selectedContact = contactName;

        contactListBox.getChildren().forEach(node -> {
            if (node instanceof HBox) {
                String id = node.getId();
                if (id != null && id.startsWith("row_")) {
                    node.setStyle(id.equals("row_" + contactName)
                            ? "-fx-background-color:#E7F5EA;-fx-cursor:hand;-fx-border-color:#F0F0F0;-fx-border-width:0 0 1 0;"
                            : "-fx-background-color:transparent;-fx-cursor:hand;-fx-border-color:#F0F0F0;-fx-border-width:0 0 1 0;");
                }
            }
        });

        resetBadge(contactName);

        String color    = getColorFor(contactName);
        String initials = contactName.equals(GENERAL) ? "#"
                : contactName.substring(0, Math.min(2, contactName.length())).toUpperCase();
        avatarHeader.setStyle("-fx-background-color:" + color + ";-fx-background-radius:50%;");
        lblAvatarHeader.setText(initials);

        if (contactName.equals(GENERAL)) {
            lblConvName.setText("Général — Salle commune");
            lblConvStatus.setText("Public");
            lblConvStatus.setStyle("-fx-font-size:11px;-fx-text-fill:#888;");
            txtInput.setPromptText("Message pour tout le monde…");
        } else {
            lblConvName.setText(contactName);
            lblConvStatus.setText("Message privé");
            lblConvStatus.setStyle("-fx-font-size:11px;-fx-text-fill:#25D366;");
            txtInput.setPromptText("Message privé pour " + contactName + "…");
        }

        renderMessages(contactName);
        txtInput.requestFocus();
    }

    // ── Rendu des messages ────────────────────────────────────────────────────

    private void renderMessages(String contactName) {
        messageBox.getChildren().clear();

        Label notice = new Label(contactName.equals(GENERAL)
                ? "Salle de discussion commune."
                : "Conversation privée avec " + contactName + ". Seuls vous deux pouvez lire ces messages.");
        notice.setWrapText(true);
        notice.setTextAlignment(TextAlignment.CENTER);
        notice.setStyle("-fx-font-size:11px;-fx-text-fill:#888;-fx-background-color:#FFF9C4;-fx-background-radius:8px;-fx-padding:6 10 6 10;");
        notice.setMaxWidth(420);
        HBox noticeBox = new HBox(notice);
        noticeBox.setAlignment(Pos.CENTER);
        messageBox.getChildren().add(noticeBox);

        for (BubbleEntry e : conversations.getOrDefault(contactName, Collections.emptyList()))
            addBubble(e, false);

        scrollToBottom();
    }

    private void addBubble(BubbleEntry entry, boolean scrollDown) {
        boolean isSent = entry.senderPseudo.equals(pseudo);

        Label msgText = new Label(entry.text);
        msgText.setWrapText(true);
        msgText.setStyle("-fx-font-size:13px;");

        Label msgTime = new Label(entry.time);
        msgTime.setStyle("-fx-font-size:10px;-fx-text-fill:#999;");

        VBox bubble = new VBox(3, msgText, msgTime);
        bubble.setPadding(new Insets(7, 10, 7, 10));
        bubble.setMaxWidth(380);

        HBox row = new HBox(bubble);
        if (isSent) {
            bubble.setStyle("-fx-background-color:#D9FDD3;-fx-background-radius:12 0 12 12;");
            row.setAlignment(Pos.CENTER_RIGHT);
        } else {
            bubble.setStyle("-fx-background-color:white;-fx-background-radius:0 12 12 12;");
            row.setAlignment(Pos.CENTER_LEFT);
            if (entry.conversationKey.equals(GENERAL)) {
                Label senderLbl = new Label(entry.senderPseudo);
                senderLbl.setStyle("-fx-font-size:11px;-fx-font-weight:bold;-fx-text-fill:" + getColorFor(entry.senderPseudo) + ";");
                bubble.getChildren().add(0, senderLbl);
            }
        }
        messageBox.getChildren().add(row);
        if (scrollDown) scrollToBottom();
    }

    private void scrollToBottom() {
        Platform.runLater(() -> { messageScroll.layout(); messageScroll.setVvalue(1.0); });
    }

    // ── Badges ────────────────────────────────────────────────────────────────

    private void incrementBadge(String name) {
        int count = unreadCounts.getOrDefault(name, 0) + 1;
        unreadCounts.put(name, count);
        contactListBox.getChildren().forEach(node -> {
            if (node instanceof HBox && ("row_" + name).equals(node.getId())) {
                ((HBox) node).getChildren().forEach(child -> {
                    if (child instanceof Label && ("badge_" + name).equals(child.getId())) {
                        ((Label) child).setText(String.valueOf(count));
                        child.setVisible(true);
                    }
                });
            }
        });
    }

    private void resetBadge(String name) {
        unreadCounts.put(name, 0);
        contactListBox.getChildren().forEach(node -> {
            if (node instanceof HBox && ("row_" + name).equals(node.getId())) {
                ((HBox) node).getChildren().forEach(child -> {
                    if (child instanceof Label && ("badge_" + name).equals(child.getId()))
                        child.setVisible(false);
                });
            }
        });
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Connexion
    // ═════════════════════════════════════════════════════════════════════════

    public boolean requestConnectionInfo() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(TITLE);
        dialog.setHeaderText("Connexion à la salle de discussion");

        TextField tfPseudo = new TextField();
        tfPseudo.setPromptText("Votre pseudo");
        TextField tfHost   = new TextField(DEFAULT_HOST);
        TextField tfPort   = new TextField(String.valueOf(DEFAULT_PORT));

        GridPane grid = new GridPane();
        grid.setHgap(10); grid.setVgap(10); grid.setPadding(new Insets(10));
        grid.addRow(0, new Label("Pseudo :"), tfPseudo);
        grid.addRow(1, new Label("Hôte :"),   tfHost);
        grid.addRow(2, new Label("Port :"),    tfPort);

        dialog.getDialogPane().setContent(grid);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        Platform.runLater(tfPseudo::requestFocus);

        Optional<ButtonType> result = dialog.showAndWait();
        if (result.isPresent() && result.get() == ButtonType.OK && !tfPseudo.getText().trim().isEmpty()) {
            this.pseudo = tfPseudo.getText().trim();
            this.host   = tfHost.getText().trim().isEmpty() ? DEFAULT_HOST : tfHost.getText().trim();
            try { this.port = Integer.parseInt(tfPort.getText().trim()); }
            catch (NumberFormatException ex) { this.port = DEFAULT_PORT; }
            return true;
        }
        return false;
    }

    public boolean connectToChatRoom() {
        try {
            httpClient = ClientBuilder.newClient();
            chatRoom   = httpClient.target("http://" + host + ":" + port + BASE_PATH).path("chatroom");

            Response r = chatRoom.path("subscribe").queryParam("pseudo", pseudo)
                    .request(MediaType.TEXT_PLAIN).post(Entity.text(""));
            try {
                if (r.getStatus() >= 300) {
                    showError("Connexion refusée", "HTTP " + r.getStatus() + "\n" + r.readEntity(String.class));
                    return false;
                }
                nextSeq.set(Long.parseLong(r.readEntity(String.class).trim()));
            } finally { r.close(); }

            running.set(true);
            startPollingThread();
            startTypingPollThread();
            return true;
        } catch (Exception e) {
            showError("Erreur de connexion", "Impossible de joindre " + host + ":" + port + "\n\n" + e.getMessage());
            return false;
        }
    }

    private void disconnect() {
        running.set(false);
        try {
            if (chatRoom != null) chatRoom.path("unsubscribe")
                    .queryParam("pseudo", pseudo).request().post(Entity.text("")).close();
            if (httpClient != null) httpClient.close();
        } catch (Exception ignored) {}
        Platform.exit();
        System.exit(0);
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Polling
    // CORRECTION : on ajoute &pseudo=<monPseudo> à l'URL du long-poll
    // ═════════════════════════════════════════════════════════════════════════

    private void startPollingThread() {
        Thread t = new Thread(() -> {
            while (running.get()) {
                try {
                    List<Message> msgs = chatRoom.path("messages")
                            .queryParam("since",  nextSeq.get())
                            .queryParam("pseudo", pseudo)      // ← CORRECTION CLEF
                            .request(MediaType.APPLICATION_JSON)
                            .get(new GenericType<List<Message>>() {});

                    if (msgs != null) {
                        for (Message m : msgs) {
                            Platform.runLater(() -> dispatchMessage(m.getText()));
                            nextSeq.set(m.getSeq() + 1);
                        }
                    }
                    refreshContactList();
                } catch (Exception e) {
                    if (!running.get()) break;
                    try { Thread.sleep(2000); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                }
            }
        }, "chat-poller");
        t.setDaemon(true);
        t.start();
    }

    private void startTypingPollThread() {
        Thread t = new Thread(() -> {
            while (running.get()) {
                try {
                    List<String> typing = chatRoom.path("typing")
                            .request(MediaType.APPLICATION_JSON)
                            .get(new GenericType<List<String>>() {});
                    Platform.runLater(() -> {
                        if (typing == null || typing.isEmpty()) { lblTyping.setText(""); return; }
                        List<String> others = new ArrayList<>(typing);
                        others.remove(pseudo);
                        lblTyping.setText(others.isEmpty() ? "" : String.join(", ", others) + " écrit…");
                    });
                    Thread.sleep(2000);
                } catch (Exception e) {
                    if (!running.get()) break;
                    try { Thread.sleep(3000); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                }
            }
        }, "typing-poller");
        t.setDaemon(true);
        t.start();
    }

    private void refreshContactList() {
        try {
            List<String> users = chatRoom.path("users")
                    .request(MediaType.APPLICATION_JSON)
                    .get(new GenericType<List<String>>() {});
            if (users == null) return;
            Platform.runLater(() -> {
                for (String u : users) {
                    if (!u.equals(pseudo) && !conversations.containsKey(u)) {
                        conversations.put(u, new ArrayList<>());
                        String color    = getColorFor(u);
                        String initials = u.substring(0, Math.min(2, u.length())).toUpperCase();
                        addContactRow(u, initials, color, "Aucun message");
                    }
                }
                // Retire les déconnectés
                List<String> toRemove = new ArrayList<>();
                conversations.keySet().forEach(k -> {
                    if (!k.equals(GENERAL) && !users.contains(k)) toRemove.add(k);
                });
                for (String k : toRemove) {
                    conversations.remove(k);
                    contactListBox.getChildren().removeIf(n -> ("row_" + k).equals(n.getId()));
                }
            });
        } catch (Exception ignored) {}
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Routage des messages entrants
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Le serveur garantit maintenant que ce client ne reçoit QUE :
     *   1. les messages publics
     *   2. les MP dont il est l'expéditeur OU le destinataire
     *
     * Il suffit donc d'identifier le type et de router vers la bonne conv.
     */
    private void dispatchMessage(String rawLine) {
        String time = LocalTime.now().format(TIME_FMT);

        // ── Message privé : "[HH:mm:ss] [MP de X → Y]: texte" ─────────
        if (rawLine.contains("[MP de ") && rawLine.contains("→")) {
            int s1 = rawLine.indexOf("[MP de ") + 7;
            int s2 = rawLine.indexOf(" →");
            int s3 = rawLine.indexOf("→ ") + 2;
            int s4 = rawLine.indexOf("]:", s3);
            if (s1 > 7 && s2 > s1 && s3 > 2 && s4 > s3) {
                String from    = rawLine.substring(s1, s2).trim();
                String to      = rawLine.substring(s3, s4).trim();
                String body    = rawLine.substring(s4 + 2).trim();
                String msgTime = extractTime(rawLine);

                // Si c'est notre propre MP, on l'a déjà affiché localement → on ignore
                if (from.equals(pseudo)) return;

                // La clé de conversation = l'autre personne
                String convKey = from.equals(pseudo) ? to : from;

                BubbleEntry entry = new BubbleEntry(from, body,
                        msgTime.isEmpty() ? time : msgTime, convKey);
                conversations.computeIfAbsent(convKey, k -> new ArrayList<>()).add(entry);

                if (selectedContact.equals(convKey)) {
                    addBubble(entry, true);
                } else if (!from.equals(pseudo)) {
                    incrementBadge(convKey);
                    updateContactPreview(convKey, body);
                }
            }
            return;
        }

        // ── Message public / système → Général ─────────────────────────
        String sender  = extractSender(rawLine);
        String body    = extractBody(rawLine);
        String msgTime = extractTime(rawLine);
        if (msgTime.isEmpty()) msgTime = time;

        BubbleEntry entry = new BubbleEntry(
                sender.isEmpty() ? "Système" : sender,
                body.isEmpty()   ? rawLine   : body,
                msgTime, GENERAL);
        conversations.computeIfAbsent(GENERAL, k -> new ArrayList<>()).add(entry);

        if (selectedContact.equals(GENERAL)) {
            addBubble(entry, true);
        } else if (!sender.equals(pseudo)) {
            incrementBadge(GENERAL);
        }
    }

    // ── Parsing ───────────────────────────────────────────────────────────────

    private String extractSender(String line) {
        int r = line.indexOf("] "); if (r < 0) return "";
        String rest = line.substring(r + 2);
        int c = rest.indexOf(": "); if (c < 0) return "";
        return rest.substring(0, c).trim();
    }

    private String extractBody(String line) {
        int r = line.indexOf("] "); if (r < 0) return line;
        String rest = line.substring(r + 2);
        int c = rest.indexOf(": "); if (c < 0) return rest;
        return rest.substring(c + 2).trim();
    }

    private String extractTime(String line) {
        if (line.startsWith("[") && line.length() > 9 && line.charAt(9) == ']')
            return line.substring(1, 6);
        return "";
    }

    private void updateContactPreview(String name, String preview) {
        contactListBox.getChildren().forEach(node -> {
            if (node instanceof HBox && ("row_" + name).equals(node.getId())) {
                ((HBox) node).getChildren().forEach(child -> {
                    if (child instanceof VBox) {
                        ((VBox) child).getChildren().forEach(lbl -> {
                            if (lbl instanceof Label && ((Label) lbl).getStyle().contains("#888")) {
                                ((Label) lbl).setText(preview.length() > 28 ? preview.substring(0, 28) + "…" : preview);
                            }
                        });
                    }
                });
            }
        });
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Envoi
    // ═════════════════════════════════════════════════════════════════════════

    private void sendMessage() {
        String text = txtInput.getText().trim();
        if (text.isEmpty()) return;

        try {
            if (selectedContact.equals(GENERAL)) {
                // Message public
                PostRequest req = new PostRequest(pseudo, text);
                chatRoom.path("messages").request()
                        .post(Entity.entity(req, MediaType.APPLICATION_JSON_TYPE)).close();
            } else {
                // Message privé — uniquement pour le contact sélectionné
                PrivateMessageRequest req = new PrivateMessageRequest(pseudo, selectedContact, text);
                Response r = chatRoom.path("messages").path("private").request()
                        .post(Entity.entity(req, MediaType.APPLICATION_JSON_TYPE));
                if (r.getStatus() >= 300) {
                    showError("Envoi impossible", "HTTP " + r.getStatus() + "\n" + r.readEntity(String.class));
                    r.close(); return;
                }
                r.close();

                // Affiche immédiatement ma propre bulle
                String time = LocalTime.now().format(TIME_FMT);
                BubbleEntry entry = new BubbleEntry(pseudo, text, time, selectedContact);
                conversations.computeIfAbsent(selectedContact, k -> new ArrayList<>()).add(entry);
                addBubble(entry, true);
                updateContactPreview(selectedContact, text);
            }

            notifyTyping(false);
            txtInput.clear();
            txtInput.requestFocus();
        } catch (Exception e) {
            showError("Erreur d'envoi", e.getMessage());
        }
    }

    private void notifyTyping(boolean isTyping) {
        if (chatRoom == null) return;
        new Thread(() -> {
            try {
                TypingNotification n = new TypingNotification(pseudo, isTyping);
                chatRoom.path("typing").request()
                        .post(Entity.entity(n, MediaType.APPLICATION_JSON_TYPE)).close();
            } catch (Exception ignored) {}
        }).start();
    }

    // ── Utilitaires ───────────────────────────────────────────────────────────

    private String getColorFor(String name) {
        if (name.equals(GENERAL)) return "#25D366";
        return avatarColors.computeIfAbsent(name, k -> {
            String c = AVATAR_COLORS[nextColorIdx % AVATAR_COLORS.length];
            nextColorIdx++;
            return c;
        });
    }

    private void showError(String title, String content) {
        Platform.runLater(() -> {
            Alert a = new Alert(Alert.AlertType.ERROR);
            a.setTitle(title); a.setHeaderText(null); a.setContentText(content); a.showAndWait();
        });
    }

    // ── Modèle d'une bulle ────────────────────────────────────────────────────

    private static class BubbleEntry {
        final String senderPseudo, text, time, conversationKey;
        BubbleEntry(String s, String t, String ti, String c) {
            senderPseudo = s; text = t; time = ti; conversationKey = c;
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // JavaFX entry point
    // ═════════════════════════════════════════════════════════════════════════

    public static class ChatApplication extends Application {
        @Override
        public void start(Stage primaryStage) {
            ChatClient client = new ChatClient();
            if (!client.requestConnectionInfo()) { Platform.exit(); return; }
            client.createGUI(primaryStage);
            if (!client.connectToChatRoom()) Platform.exit();
        }
        public static void main(String[] args) { launch(args); }
    }
}
