package com.medichannel.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

/** Maps the {@code chat_messages} table. Message text is stored as ciphertext only. */
@Entity
@Table(name = "chat_messages", schema = "public")
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "appointment_id", nullable = false)
    private Long appointmentId;

    @Column(name = "sender_user_id", nullable = false)
    private Long senderUserId;

    @Column(name = "message_ciphertext", nullable = false, columnDefinition = "text")
    private String messageCiphertext;

    @Column(name = "sent_at", nullable = false)
    private OffsetDateTime sentAt;

    @Column(name = "read_status", nullable = false)
    private boolean readStatus;

    public ChatMessage() {
    }

    public ChatMessage(
            Long appointmentId,
            Long senderUserId,
            String messageCiphertext,
            OffsetDateTime sentAt) {
        this.appointmentId = appointmentId;
        this.senderUserId = senderUserId;
        this.messageCiphertext = messageCiphertext;
        this.sentAt = sentAt;
        this.readStatus = false;
    }

    public Long getId() {
        return id;
    }

    public Long getAppointmentId() {
        return appointmentId;
    }

    public Long getSenderUserId() {
        return senderUserId;
    }

    public String getMessageCiphertext() {
        return messageCiphertext;
    }

    public OffsetDateTime getSentAt() {
        return sentAt;
    }

    public boolean isReadStatus() {
        return readStatus;
    }

    public void setReadStatus(boolean readStatus) {
        this.readStatus = readStatus;
    }
}
