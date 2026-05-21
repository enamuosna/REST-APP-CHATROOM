package com.chat.server;

import com.chat.model.Message;
import com.chat.model.PostRequest;
import com.chat.model.PrivateMessageRequest;
import com.chat.model.TypingNotification;

import javax.ws.rs.*;
import javax.ws.rs.container.AsyncResponse;
import javax.ws.rs.container.Suspended;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Path("/chatroom")
public class ChatRoomResource {

    private static final ChatRoomState STATE = new ChatRoomState();
    private static final long LONG_POLL_TIMEOUT_SEC = 30;

    // Abonnement

    @POST @Path("/subscribe") @Produces(MediaType.TEXT_PLAIN)
    public Response subscribe(@QueryParam("pseudo") String pseudo) {
        try {
            long startSeq = STATE.subscribe(pseudo);
            return Response.ok(Long.toString(startSeq)).build();
        } catch (IllegalArgumentException e) {
            return Response.status(Response.Status.BAD_REQUEST).entity(e.getMessage()).build();
        } catch (IllegalStateException e) {
            return Response.status(Response.Status.CONFLICT).entity(e.getMessage()).build();
        }
    }

    @POST @Path("/unsubscribe")
    public Response unsubscribe(@QueryParam("pseudo") String pseudo) {
        STATE.unsubscribe(pseudo);
        return Response.ok().build();
    }

    // Messages publics

    @POST @Path("/messages") @Consumes(MediaType.APPLICATION_JSON)
    public Response postMessage(PostRequest req) {
        if (req == null || req.getPseudo() == null || req.getMessage() == null)
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("Champs pseudo et message requis.").build();
        try {
            STATE.postMessage(req.getPseudo(), req.getMessage());
            return Response.ok().build();
        } catch (IllegalStateException e) {
            return Response.status(Response.Status.BAD_REQUEST).entity(e.getMessage()).build();
        }
    }

    /**
     * Long-poll : GET /chatroom/messages?since=N&pseudo=monPseudo
     *
     * le paramètre `pseudo` est maintenant obligatoire pour que
     * le serveur sache à qui livrer les messages privés.
     * Les messages publics sont livrés à tous ; les MP uniquement à from/to.
     */
    @GET @Path("/messages") @Produces(MediaType.APPLICATION_JSON)
    public void getMessages(
            @QueryParam("since")  @DefaultValue("0") long since,
            @QueryParam("pseudo") @DefaultValue("")  String pseudo,
            @Suspended AsyncResponse async) {

        async.setTimeout(LONG_POLL_TIMEOUT_SEC, TimeUnit.SECONDS);
        async.setTimeoutHandler(ar -> {
            STATE.removeWaiter(ar);
            ar.resume(Collections.<Message>emptyList());
        });
        STATE.poll(since, pseudo, async);   // pseudo transmis au state
    }

    // Messages privés

    @POST @Path("/messages/private") @Consumes(MediaType.APPLICATION_JSON)
    public Response postPrivateMessage(PrivateMessageRequest req) {
        if (req == null || req.getFrom() == null || req.getTo() == null || req.getMessage() == null)
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("Champs from, to et message requis.").build();
        try {
            STATE.postPrivateMessage(req.getFrom(), req.getTo(), req.getMessage());
            return Response.ok().build();
        } catch (IllegalStateException e) {
            return Response.status(Response.Status.BAD_REQUEST).entity(e.getMessage()).build();
        }
    }

    //  Historique public paginé

    @GET @Path("/messages/history") @Produces(MediaType.APPLICATION_JSON)
    public List<Message> getHistory(
            @QueryParam("page") @DefaultValue("0")  int page,
            @QueryParam("size") @DefaultValue("20") int size) {
        if (size < 1 || size > 100) size = 20;
        return STATE.getHistory(page, size);
    }

    // ── Utilisateurs ──────────────────────────────────────────────────────────

    @GET @Path("/users") @Produces(MediaType.APPLICATION_JSON)
    public List<String> getUsers() { return STATE.getUsers(); }

    @GET @Path("/users/count") @Produces(MediaType.TEXT_PLAIN)
    public String userCount() { return Integer.toString(STATE.userCount()); }

    // ── Indicateur de frappe ──────────────────────────────────────────────────

    @POST @Path("/typing") @Consumes(MediaType.APPLICATION_JSON)
    public Response setTyping(TypingNotification notif) {
        if (notif == null || notif.getPseudo() == null)
            return Response.status(Response.Status.BAD_REQUEST).build();
        STATE.setTyping(notif.getPseudo(), notif.isTyping());
        return Response.ok().build();
    }

    @GET @Path("/typing") @Produces(MediaType.APPLICATION_JSON)
    public List<String> getTypingUsers() { return STATE.getTypingUsers(); }
}
