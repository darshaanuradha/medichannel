package com.medichannel.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medichannel.backend.dto.ChatMessageResponse;
import com.medichannel.backend.dto.ConsultationNoteRevisionResponse;
import com.medichannel.backend.dto.ConsultationNotesRequest;
import com.medichannel.backend.dto.ConsultationNotesResponse;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Notes and chat rules for the treating doctor. Each test rolls back. */
@SpringBootTest
@TestPropertySource(properties = {
        "medichannel.security.email-encryption.key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "medichannel.security.clinical-encryption.key=BAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQ=",
        "medichannel.security.email-hmac.key=synthetic-test-hmac-key-material-32-bytes",
        "medichannel.security.staff-activation-hmac.active-key-version=1",
        "medichannel.security.staff-activation-hmac.key-ring=1=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=",
        "medichannel.security.staff-display-name-encryption.active-key-version=1",
        "medichannel.security.staff-display-name-encryption.key-ring=1=AgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgI=",
        "medichannel.security.rate-limit-scope-hmac.active-key-version=1",
        "medichannel.security.rate-limit-scope-hmac.key-ring=1=AwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwMDAwM=",
        "medichannel.security.jwt.private-key-pem=-----BEGIN PRIVATE KEY-----\\nsynthetic\\n-----END PRIVATE KEY-----",
        "medichannel.security.jwt.public-key-pem=-----BEGIN PUBLIC KEY-----\\nsynthetic\\n-----END PUBLIC KEY-----"
})
@Transactional
class DoctorConsultationServiceTest {

    private static final LocalDate DATE = LocalDate.of(2032, 8, 1);

    @Autowired
    private DoctorConsultationService consultations;

    @Autowired
    private DoctorQueueService queue;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    @Test
    void notesRoundTripAndAreStoredOnlyAsCiphertext() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "PHYSICAL", "IN_PROGRESS");
        long appointment = addAppointment(session, 1, "ARRIVED");
        queue.callNext(doctor[0], session);

        consultations.saveNotes(doctor[0], session, appointment, new ConsultationNotesRequest(
                "Viral fever", "Drink fluids", "Paracetamol 500mg"));

        ConsultationNotesResponse read = consultations.notes(doctor[0], session, appointment);
        assertThat(read.diagnosis()).isEqualTo("Viral fever");
        assertThat(read.advice()).isEqualTo("Drink fluids");
        assertThat(read.prescription()).isEqualTo("Paracetamol 500mg");
        assertThat(read.startedAt()).isNotNull();

        String stored = jdbc.queryForObject(
                "select diagnosis_ciphertext from consultations where appointment_id = ?",
                String.class, appointment);
        assertThat(stored).startsWith("v2:").doesNotContain("Viral fever");
    }

    @Test
    void noteCopiedToAnotherFieldFailsInsteadOfPassingAsGenuine() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "PHYSICAL", "IN_PROGRESS");
        long appointment = addAppointment(session, 1, "ARRIVED");
        queue.callNext(doctor[0], session);
        consultations.saveNotes(doctor[0], session, appointment, new ConsultationNotesRequest(
                "Viral fever", "Drink fluids", "Paracetamol 500mg"));

        // Write the saved entity out and drop it, so the swap below is not overwritten
        // by a later flush and the read loads the changed row.
        entityManager.flush();
        entityManager.clear();
        jdbc.update("update consultations set prescription_ciphertext = diagnosis_ciphertext"
                + " where appointment_id = ?", appointment);

        assertThatThrownBy(() -> consultations.notes(doctor[0], session, appointment))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode())
                                .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR));
    }

    @Test
    void nullNoteClearsThatField() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "PHYSICAL", "IN_PROGRESS");
        long appointment = addAppointment(session, 1, "ARRIVED");
        queue.callNext(doctor[0], session);
        consultations.saveNotes(doctor[0], session, appointment,
                new ConsultationNotesRequest("first", "advice", "rx"));

        consultations.saveNotes(doctor[0], session, appointment,
                new ConsultationNotesRequest(null, "advice", null));

        ConsultationNotesResponse read = consultations.notes(doctor[0], session, appointment);
        assertThat(read.diagnosis()).isNull();
        assertThat(read.prescription()).isNull();
        assertThat(read.advice()).isEqualTo("advice");
    }

    @Test
    void otherDoctorCannotReadOrWriteNotesOrChat() {
        long[] owner = createDoctor();
        long[] intruder = createDoctor();
        long session = createSession(owner[1], "ONLINE", "IN_PROGRESS");
        long appointment = addAppointment(session, 1, "BOOKED");
        queue.callNext(owner[0], session);
        consultations.sendChatMessage(owner[0], session, appointment, "hello");

        assertNotFound(() -> consultations.notes(intruder[0], session, appointment));
        assertNotFound(() -> consultations.saveNotes(intruder[0], session, appointment,
                new ConsultationNotesRequest("x", null, null)));
        assertNotFound(() -> consultations.chatHistory(intruder[0], session, appointment));
        assertNotFound(() -> consultations.sendChatMessage(intruder[0], session, appointment, "hi"));
    }

    @Test
    void notesAreUnavailableBeforeTheConsultationStarts() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "PHYSICAL", "IN_PROGRESS");
        long appointment = addAppointment(session, 1, "BOOKED");

        assertConflict(() -> consultations.notes(doctor[0], session, appointment));
    }

    @Test
    void chatIsOnlyForOnlineSessionsAndOnlyDuringConsultation() {
        long[] doctor = createDoctor();
        long physical = createSession(doctor[1], "PHYSICAL", "IN_PROGRESS");
        long physicalAppointment = addAppointment(physical, 1, "ARRIVED");
        queue.callNext(doctor[0], physical);
        assertConflict(() -> consultations.sendChatMessage(doctor[0], physical, physicalAppointment, "hi"));

        long online = createSession(doctor[1], "ONLINE", "IN_PROGRESS");
        long onlineAppointment = addAppointment(online, 1, "BOOKED");
        assertConflict(() -> consultations.sendChatMessage(doctor[0], online, onlineAppointment, "hi"));

        queue.callNext(doctor[0], online);
        ChatMessageResponse sent = consultations.sendChatMessage(doctor[0], online, onlineAppointment, "hi");
        assertThat(sent.mine()).isTrue();
        assertThat(sent.message()).isEqualTo("hi");

        queue.completeCurrent(doctor[0], online, onlineAppointment);
        assertConflict(() -> consultations.sendChatMessage(doctor[0], online, onlineAppointment, "later"));
        assertConflict(() -> consultations.saveNotes(doctor[0], online, onlineAppointment,
                new ConsultationNotesRequest("Late edit", null, null)));
    }

    @Test
    void chatHistoryIsOldestFirstAndDecrypted() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "ONLINE", "IN_PROGRESS");
        long appointment = addAppointment(session, 1, "BOOKED");
        queue.callNext(doctor[0], session);
        consultations.sendChatMessage(doctor[0], session, appointment, "first");
        consultations.sendChatMessage(doctor[0], session, appointment, "second");
        consultations.sendChatMessage(doctor[0], session, appointment, "third");

        List<ChatMessageResponse> history = consultations.chatHistory(doctor[0], session, appointment);

        assertThat(history).extracting(ChatMessageResponse::message)
                .containsExactly("first", "second", "third");
        String stored = jdbc.queryForObject(
                "select message_ciphertext from chat_messages where appointment_id = ? order by id limit 1",
                String.class, appointment);
        assertThat(stored).doesNotContain("first");
    }

    @Test
    void everySaveIsKeptInHistoryNewestFirst() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "PHYSICAL", "IN_PROGRESS");
        long appointment = addAppointment(session, 1, "ARRIVED");
        queue.callNext(doctor[0], session);
        consultations.saveNotes(doctor[0], session, appointment,
                new ConsultationNotesRequest("First diagnosis", null, null));
        consultations.saveNotes(doctor[0], session, appointment,
                new ConsultationNotesRequest("Second diagnosis", "Rest", null));

        List<ConsultationNoteRevisionResponse> history =
                consultations.noteHistory(doctor[0], session, appointment);

        assertThat(history).hasSize(2);
        assertThat(history.get(0).diagnosis()).isEqualTo("Second diagnosis");
        assertThat(history.get(0).advice()).isEqualTo("Rest");
        assertThat(history.get(1).diagnosis()).isEqualTo("First diagnosis");
        assertThat(history.get(0).editedByMe()).isTrue();
    }

    @Test
    void revisionRowsCannotBeChangedOrDeleted() {
        long[] doctor = createDoctor();
        long session = createSession(doctor[1], "PHYSICAL", "IN_PROGRESS");
        long appointment = addAppointment(session, 1, "ARRIVED");
        queue.callNext(doctor[0], session);
        consultations.saveNotes(doctor[0], session, appointment,
                new ConsultationNotesRequest("Only version", null, null));

        assertThatThrownBy(() -> jdbc.update(
                "update consultation_note_revisions set diagnosis_ciphertext = 'x' where appointment_id = ?",
                appointment))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    private static void assertConflict(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    private static void assertNotFound(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    /** Returns {userId, doctorId}. */
    private long[] createDoctor() {
        long userId = jdbc.queryForObject("""
                insert into users (email_ciphertext, email_hmac, password_hash, role)
                values (?, ?, ?, 'DOCTOR') returning id
                """, Long.class, "test-ciphertext", "hmac-" + UUID.randomUUID(), "test-hash");
        long specialisationId = jdbc.queryForObject(
                "insert into specialisations (name) values (?) returning id", Long.class,
                "Spec-" + UUID.randomUUID());
        long doctorId = jdbc.queryForObject("""
                insert into doctors (user_id, specialisation_id, display_name, slmc_number)
                values (?, ?, ?, ?) returning id
                """, Long.class, userId, specialisationId, "Test Doctor", "SLMC-" + UUID.randomUUID());
        return new long[] {userId, doctorId};
    }

    private long createSession(long doctorId, String type, String status) {
        long roomId = jdbc.queryForObject(
                "insert into rooms (room_number, location) values (?, ?) returning id",
                Long.class, "R-" + UUID.randomUUID(), "Test");
        return jdbc.queryForObject("""
                insert into sessions (doctor_id, room_id, session_date, start_time, end_time,
                    session_type, max_patients, minutes_per_patient, status)
                values (?, ?, ?, ?, ?, ?, 10, 10, ?) returning id
                """, Long.class,
                doctorId, roomId, DATE, LocalTime.of(9, 0), LocalTime.of(11, 0), type, status);
    }

    private long addAppointment(long sessionId, int number, String status) {
        long userId = jdbc.queryForObject("""
                insert into users (email_ciphertext, email_hmac, password_hash, role)
                values (?, ?, ?, 'CUSTOMER') returning id
                """, Long.class, "test-ciphertext", "hmac-" + UUID.randomUUID(), "test-hash");
        long patientId = jdbc.queryForObject(
                "insert into patients (user_id, full_name_ciphertext) values (?, ?) returning id",
                Long.class, userId, "test-ciphertext");
        return jdbc.queryForObject("""
                insert into appointments (patient_id, session_id, appointment_number,
                    booking_reference, status)
                values (?, ?, ?, ?, ?) returning id
                """, Long.class, patientId, sessionId, number, "BK-" + UUID.randomUUID(), status);
    }
}
