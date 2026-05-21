package com.chat.model;

/**
 * Payload JSON pour POST /chatroom/messages.
 */
public class PostRequest {

    private String pseudo;
    private String message;

    public PostRequest() {
    }

    public PostRequest(String pseudo, String message) {
        this.pseudo = pseudo;
        this.message = message;
    }

    public String getPseudo() {
        return pseudo;
    }

    public void setPseudo(String pseudo) {
        this.pseudo = pseudo;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
