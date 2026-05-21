package com.chat.model;

/**
 * Message diffusé dans la salle de discussion.
 * DTO sérialisé en JSON par Jackson lors du long-polling.
 */
public class Message {

    private long seq;
    private String timestamp;
    private String text;

    public Message() {
    }

    public Message(long seq, String timestamp, String text) {
        this.seq = seq;
        this.timestamp = timestamp;
        this.text = text;
    }

    public long getSeq() {
        return seq;
    }

    public void setSeq(long seq) {
        this.seq = seq;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }
}
