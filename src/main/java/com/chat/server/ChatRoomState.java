package com.chat.server;

import com.chat.model.Message;
import javax.ws.rs.container.AsyncResponse;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class ChatRoomState {

    // ── Waiter : un client en attente de messages ─────────────────────────────
    private static final class Waiter {
        final long          since;
        final String        pseudo;   // qui attend — nécessaire pour filtrer les MP
        final AsyncResponse async;

        Waiter(long since, String pseudo, AsyncResponse async) {
            this.since  = since;
            this.pseudo = pseudo;
            this.async  = async;
        }
    }

    // ── Message privé (stocké séparément, invisible aux autres) ───────────────
    private static final class PrivateMsg {
        final long   seq;
        final String from;
        final String to;
        final String formattedText;

        PrivateMsg(long seq, String from, String to, String formattedText) {
            this.seq           = seq;
            this.from          = from;
            this.to            = to;
            this.formattedText = formattedText;
        }

        /** Ce message concerne-t-il ce pseudo ? */
        boolean involves(String pseudo) {
            return from.equals(pseudo) || to.equals(pseudo);
        }
    }

    // ── État ──────────────────────────────────────────────────────────────────
    private final Set<String>       users          = new LinkedHashSet<>();
    private final List<Message>     publicMessages = new ArrayList<>();   // visibles par tous
    private final List<PrivateMsg>  privateMessages = new ArrayList<>();  // filtrés par pseudo
    private final List<Waiter>      waiters         = new ArrayList<>();
    private final Map<String, Long> typingMap       = new HashMap<>();

    private final DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss");
    private long nextSeq = 0;

    // ── Abonnement ────────────────────────────────────────────────────────────

    public synchronized long subscribe(String pseudo) {
        if (pseudo == null || pseudo.trim().isEmpty())
            throw new IllegalArgumentException("Pseudo requis.");
        if (users.contains(pseudo))
            throw new IllegalStateException("Le pseudo '" + pseudo + "' est déjà utilisé.");

        long startSeq = nextSeq;
        users.add(pseudo);
        System.out.println("[" + now() + "] " + pseudo + " a rejoint.");
        appendPublicMessage("*** " + pseudo + " a rejoint la discussion ***");
        return startSeq;
    }

    public synchronized void unsubscribe(String pseudo) {
        if (users.remove(pseudo)) {
            typingMap.remove(pseudo);
            System.out.println("[" + now() + "] " + pseudo + " a quitté.");
            appendPublicMessage("*** " + pseudo + " a quitté la discussion ***");
        }
    }

    // ── Messages publics ──────────────────────────────────────────────────────

    public synchronized void postMessage(String pseudo, String text) {
        if (!users.contains(pseudo))
            throw new IllegalStateException("L'utilisateur '" + pseudo + "' n'est pas abonné.");
        typingMap.remove(pseudo);
        String formatted = "[" + now() + "] " + pseudo + ": " + text;
        System.out.println(formatted);
        appendPublicMessage(formatted);
    }

    // ── Messages privés ───────────────────────────────────────────────────────
    //
    //  CORRECTION : on n'ajoute plus le MP dans la liste publique.
    //  Il est stocké dans privateMessages et n'est livré QUE à from et to.

    public synchronized void postPrivateMessage(String from, String to, String text) {
        if (!users.contains(from))
            throw new IllegalStateException("Expéditeur non abonné.");
        if (!users.contains(to))
            throw new IllegalStateException("Destinataire '" + to + "' introuvable.");

        String formatted = "[" + now() + "] [MP de " + from + " → " + to + "]: " + text;
        System.out.println(formatted);
        appendPrivateMessage(from, to, formatted);
    }

    // ── Utilisateurs ─────────────────────────────────────────────────────────

    public synchronized int userCount() { return users.size(); }

    public synchronized List<String> getUsers() { return new ArrayList<>(users); }

    // ── Indicateur de frappe ──────────────────────────────────────────────────

    public synchronized void setTyping(String pseudo, boolean isTyping) {
        if (!users.contains(pseudo)) return;
        if (isTyping) typingMap.put(pseudo, System.currentTimeMillis());
        else          typingMap.remove(pseudo);
    }

    public synchronized List<String> getTypingUsers() {
        long now = System.currentTimeMillis();
        typingMap.entrySet().removeIf(e -> now - e.getValue() > 5_000);
        return new ArrayList<>(typingMap.keySet());
    }

    // ── Historique paginé ─────────────────────────────────────────────────────

    public synchronized List<Message> getHistory(int page, int size) {
        int total = publicMessages.size();
        int from  = Math.max(0, total - (page + 1) * size);
        int to    = Math.max(0, total - page * size);
        if (from >= to) return Collections.emptyList();
        List<Message> slice = new ArrayList<>(publicMessages.subList(from, to));
        Collections.reverse(slice);
        return slice;
    }

    // ── Long-poll ─────────────────────────────────────────────────────────────
    //
    //  CORRECTION : poll() prend maintenant le pseudo du demandeur.
    //  snapshotFor(since, pseudo) renvoie messages publics + MP de/pour ce pseudo.

    public synchronized void poll(long since, String pseudo, AsyncResponse async) {
        List<Message> available = snapshotFor(since, pseudo);
        if (!available.isEmpty()) {
            async.resume(available);
            return;
        }
        waiters.add(new Waiter(since, pseudo, async));
    }

    public synchronized void removeWaiter(AsyncResponse async) {
        waiters.removeIf(w -> w.async == async);
    }

    // ── Interne ───────────────────────────────────────────────────────────────

    /** Ajoute un message public et réveille TOUS les waiters. */
    private void appendPublicMessage(String text) {
        Message msg = new Message(nextSeq, now(), text);
        nextSeq++;
        publicMessages.add(msg);

        List<Waiter> toResume = new ArrayList<>();
        for (Waiter w : waiters) {
            if (msg.getSeq() >= w.since) toResume.add(w);
        }
        waiters.removeAll(toResume);
        for (Waiter w : toResume) {
            try { w.async.resume(snapshotFor(w.since, w.pseudo)); }
            catch (Exception e) { System.err.println("Erreur long-poll: " + e.getMessage()); }
        }
    }

    /**
     * Ajoute un message privé et réveille SEULEMENT les waiters
     * dont le pseudo est from ou to.
     */
    private void appendPrivateMessage(String from, String to, String formattedText) {
        PrivateMsg pm = new PrivateMsg(nextSeq, from, to, formattedText);
        nextSeq++;
        privateMessages.add(pm);

        List<Waiter> toResume = new ArrayList<>();
        for (Waiter w : waiters) {
            if (pm.seq >= w.since && pm.involves(w.pseudo)) toResume.add(w);
        }
        waiters.removeAll(toResume);
        for (Waiter w : toResume) {
            try { w.async.resume(snapshotFor(w.since, w.pseudo)); }
            catch (Exception e) { System.err.println("Erreur long-poll MP: " + e.getMessage()); }
        }
    }

    /**
     * Construit la liste des messages destinés à `pseudo` depuis `since` :
     *   • tous les messages publics dont seq >= since
     *   • les messages privés impliquant `pseudo` dont seq >= since
     * Trié par seq croissant.
     */
    private List<Message> snapshotFor(long since, String pseudo) {
        List<Message> out = new ArrayList<>();

        for (Message m : publicMessages) {
            if (m.getSeq() >= since) out.add(m);
        }

        if (pseudo != null && !pseudo.isEmpty()) {
            for (PrivateMsg pm : privateMessages) {
                if (pm.seq >= since && pm.involves(pseudo)) {
                    out.add(new Message(pm.seq, now(), pm.formattedText));
                }
            }
            // Re-trier par seq (mélange de publics et privés)
            out.sort(Comparator.comparingLong(Message::getSeq));
        }

        return out;
    }

    private String now() {
        return LocalDateTime.now().format(timeFormatter);
    }
}
