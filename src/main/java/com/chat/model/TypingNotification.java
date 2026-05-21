package com.chat.model;

public class TypingNotification {
    private String pseudo;
    private boolean typing;

    public TypingNotification() {}

    public TypingNotification(String pseudo, boolean typing) {
        this.pseudo = pseudo;
        this.typing = typing;
    }

    public String getPseudo()  { return pseudo; }
    public void setPseudo(String pseudo) { this.pseudo = pseudo; }

    public boolean isTyping()  { return typing; }
    public void setTyping(boolean typing) { this.typing = typing; }
}