package com.medichannel.backend.service;

import com.medichannel.backend.dto.ChatMessageResponse;
import com.medichannel.backend.dto.ConsultationNotesRequest;
import com.medichannel.backend.dto.ConsultationNoteRevisionResponse;
import com.medichannel.backend.dto.ConsultationNotesResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.ChatMessage;
import com.medichannel.backend.entity.ClinicSession;
import com.medichannel.backend.entity.Consultation;
import com.medichannel.backend.entity.ConsultationNoteRevision;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.ChatMessageRepository;
import com.medichannel.backend.repository.ClinicSessionRepository;
import com.medichannel.backend.repository.ConsultationNoteRevisionRepository;
import com.medichannel.backend.repository.ConsultationRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Consultation notes and the private online chat, for the treating doctor only.
 *
 * <p>Every method first checks that the session belongs to the signed-in
 * doctor and that the appointment is in that session. Other doctors get 404.
 * Clinical text is encrypted before it is stored and decrypted only here.
 */
@Service
public class DoctorConsultationService {

    static final int CHAT_HISTORY_LIMIT = 100;
    static final int NOTE_HISTORY_LIMIT = 50;
    private static final String IN_CONSULTATION = "in_consultation";

    private final DoctorScheduleService schedule;
    private final ClinicSessionRepository sessions;
    private final AppointmentRepository appointments;
    private final ConsultationRepository consultations;
    private final ChatMessageRepository messages;
    private final ConsultationNoteRevisionRepository revisions;
    private final ClinicalEncryptionService encryption;
    private final Clock clock;

    public DoctorConsultationService(
            DoctorScheduleService schedule,
            ClinicSessionRepository sessions,
            AppointmentRepository appointments,
            ConsultationRepository consultations,
            ChatMessageRepository messages,
            ConsultationNoteRevisionRepository revisions,
            ClinicalEncryptionService encryption,
            Clock clinicClock) {
        this.schedule = schedule;
        this.sessions = sessions;
        this.appointments = appointments;
        this.consultations = consultations;
        this.messages = messages;
        this.revisions = revisions;
        this.encryption = encryption;
        this.clock = clinicClock;
    }

    @Transactional(readOnly = true)
    public ConsultationNotesResponse notes(long userId, long sessionId, long appointmentId) {
        Appointment appointment = ownedAppointment(userId, sessionId, appointmentId);
        Consultation consultation = startedConsultation(appointment);
        return new ConsultationNotesResponse(
                consultation.getStartedAt(),
                consultation.getEndedAt(),
                readNote(consultation.getDiagnosisCiphertext(), noteContext(appointment.getId(), "diagnosis")),
                readNote(consultation.getAdviceCiphertext(), noteContext(appointment.getId(), "advice")),
                readNote(consultation.getPrescriptionCiphertext(), noteContext(appointment.getId(), "prescription")));
    }

    /**
     * Replaces the three notes and appends the new version to the history.
     * A null value clears that note. The session is locked so saves for one
     * session are recorded in order.
     */
    @Transactional
    public ConsultationNotesResponse saveNotes(
            long userId, long sessionId, long appointmentId, ConsultationNotesRequest request) {
        long doctorId = schedule.doctorIdFor(userId);
        sessions.findByIdAndDoctorIdForUpdate(sessionId, doctorId)
                .orElseThrow(() -> notFound("Session not found"));
        Appointment appointment = ownedAppointment(userId, sessionId, appointmentId);
        Consultation consultation = startedConsultation(appointment);
        String diagnosis = writeNote(request.diagnosis(), noteContext(appointment.getId(), "diagnosis"));
        String advice = writeNote(request.advice(), noteContext(appointment.getId(), "advice"));
        String prescription = writeNote(request.prescription(), noteContext(appointment.getId(), "prescription"));
        consultation.replaceNotes(diagnosis, advice, prescription);
        revisions.save(new ConsultationNoteRevision(
                appointment.getId(), diagnosis, advice, prescription, userId, OffsetDateTime.now(clock)));
        return new ConsultationNotesResponse(
                consultation.getStartedAt(),
                consultation.getEndedAt(),
                request.diagnosis(),
                request.advice(),
                request.prescription());
    }

    /** Earlier and current versions of the notes, newest first. */
    @Transactional(readOnly = true)
    public List<ConsultationNoteRevisionResponse> noteHistory(
            long userId, long sessionId, long appointmentId) {
        Appointment appointment = ownedAppointment(userId, sessionId, appointmentId);
        startedConsultation(appointment);
        return revisions.findByAppointmentIdOrderByEditedAtDescIdDesc(
                        appointment.getId(), PageRequest.of(0, NOTE_HISTORY_LIMIT))
                .stream()
                .map(revision -> new ConsultationNoteRevisionResponse(
                        revision.getId(),
                        revision.getEditedAt(),
                        revision.getEditedByUserId() == userId,
                        readNote(revision.getDiagnosisCiphertext(), noteContext(appointment.getId(), "diagnosis")),
                        readNote(revision.getAdviceCiphertext(), noteContext(appointment.getId(), "advice")),
                        readNote(revision.getPrescriptionCiphertext(), noteContext(appointment.getId(), "prescription"))))
                .toList();
    }

    /** The newest {@value #CHAT_HISTORY_LIMIT} messages, oldest first. Online sessions only. */
    @Transactional(readOnly = true)
    public List<ChatMessageResponse> chatHistory(long userId, long sessionId, long appointmentId) {
        Appointment appointment = ownedAppointment(userId, sessionId, appointmentId);
        requireOnlineChat(sessionId);
        startedConsultation(appointment);
        List<ChatMessage> newestFirst = messages.findByAppointmentIdOrderBySentAtDescIdDesc(
                appointment.getId(), PageRequest.of(0, CHAT_HISTORY_LIMIT));
        List<ChatMessage> oldestFirst = new ArrayList<>(newestFirst);
        Collections.reverse(oldestFirst);
        return oldestFirst.stream()
                .map(message -> new ChatMessageResponse(
                        message.getId(),
                        message.getSentAt(),
                        message.getSenderUserId() == userId,
                        decryptMessage(message, appointment.getId())))
                .toList();
    }

    /** Sends a message. Allowed only while the patient is in consultation, in an online session. */
    @Transactional
    public ChatMessageResponse sendChatMessage(
            long userId, long sessionId, long appointmentId, String text) {
        // Lock the session like the queue actions do, so a message cannot commit
        // after the consultation has been completed.
        long doctorId = schedule.doctorIdFor(userId);
        sessions.findByIdAndDoctorIdForUpdate(sessionId, doctorId)
                .orElseThrow(() -> notFound("Session not found"));
        Appointment appointment = ownedAppointment(userId, sessionId, appointmentId);
        requireOnlineChat(sessionId);
        if (!IN_CONSULTATION.equals(appointment.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Chat is open only while the patient is in consultation");
        }
        startedConsultation(appointment);
        OffsetDateTime sentAt = OffsetDateTime.now(clock);
        ChatMessage saved = messages.save(new ChatMessage(
                appointment.getId(), userId,
                encryption.encrypt(text, chatContext(appointment.getId(), userId)), sentAt));
        return new ChatMessageResponse(saved.getId(), sentAt, true, text);
    }

    private Appointment ownedAppointment(long userId, long sessionId, long appointmentId) {
        long doctorId = schedule.doctorIdFor(userId);
        sessions.findByIdAndDoctorId(sessionId, doctorId)
                .orElseThrow(() -> notFound("Session not found"));
        return appointments.findByIdAndSessionId(appointmentId, sessionId)
                .orElseThrow(() -> notFound("Appointment not found"));
    }

    private void requireOnlineChat(long sessionId) {
        ClinicSession session = sessions.findById(sessionId)
                .orElseThrow(() -> notFound("Session not found"));
        if (!"online".equals(session.getSessionType())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Chat is available only for online sessions");
        }
    }

    private Consultation startedConsultation(Appointment appointment) {
        return consultations.findByAppointmentId(appointment.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "Consultation has not started for this appointment"));
    }

    // A message that cannot be decrypted (for example after a key change) is shown as a
    // placeholder, so one bad row does not hide the rest of the chat.
    private String decryptMessage(ChatMessage message, long appointmentId) {
        try {
            return encryption.decrypt(message.getMessageCiphertext(),
                    chatContext(appointmentId, message.getSenderUserId()));
        } catch (IllegalArgumentException | IllegalStateException failure) {
            return "[message unavailable]";
        }
    }

    // The context ties each ciphertext to its row and field, so a value copied or
    // swapped in the database fails to decrypt.
    private static String noteContext(long appointmentId, String field) {
        return "consultation:" + appointmentId + ":" + field;
    }

    private static String chatContext(long appointmentId, long senderUserId) {
        return "chat:" + appointmentId + ":" + senderUserId;
    }

    private String writeNote(String plaintext, String context) {
        return plaintext == null ? null : encryption.encrypt(plaintext, context);
    }

    private String readNote(String ciphertext, String context) {
        if (ciphertext == null) {
            return null;
        }
        try {
            return encryption.decrypt(ciphertext, context);
        } catch (IllegalArgumentException | IllegalStateException failure) {
            // Do not include the ciphertext or the content in the response.
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Clinical record could not be read");
        }
    }

    private static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
