package com.medichannel.backend.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.ClinicSession;
import com.medichannel.backend.repository.ClinicSessionRepository;
import com.medichannel.backend.service.BookingException.Reason;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(AppointmentBookingServiceTest.FixedClockConfiguration.class)
class AppointmentBookingServiceTest {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private static final LocalDate SESSION_DATE = LocalDate.of(2031, 3, 10);

    @Autowired
    private AppointmentBookingService bookings;

    @Autowired
    private ClinicSessionRepository sessions;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    @Test
    void numbersStartAtOneAndIncrease() {
        long sessionId = createSession("physical", LocalTime.of(9, 0), 5, 10, 0);
        clock.setTo(ZonedDateTime.of(SESSION_DATE.minusDays(1), LocalTime.of(9, 0), COLOMBO));

        Appointment first = bookings.book(createPatient(), sessionId);
        Appointment second = bookings.book(createPatient(), sessionId);

        assertThat(first.getAppointmentNumber()).isEqualTo(1);
        assertThat(second.getAppointmentNumber()).isEqualTo(2);
    }

    @Test
    void sessionFullRejectsBookingBeyondMaxPatients() {
        long sessionId = createSession("physical", LocalTime.of(9, 0), 1, 10, 0);
        clock.setTo(ZonedDateTime.of(SESSION_DATE.minusDays(1), LocalTime.of(9, 0), COLOMBO));

        bookings.book(createPatient(), sessionId);

        assertThatThrownBy(() -> bookings.book(createPatient(), sessionId))
                .isInstanceOfSatisfying(BookingException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.SESSION_FULL));
    }

    @Test
    void simultaneousBookingsForLastNumbersNeverExceedCapacity() throws Exception {
        int capacity = 3;
        int requests = 10;
        long sessionId = createSession("physical", LocalTime.of(9, 0), capacity, 10, 0);
        clock.setTo(ZonedDateTime.of(SESSION_DATE.minusDays(1), LocalTime.of(9, 0), COLOMBO));

        List<Long> patients = IntStream.range(0, requests)
                .mapToObj(i -> createPatient())
                .toList();

        ExecutorService pool = Executors.newFixedThreadPool(requests);
        try {
            List<Future<Object>> results = new ArrayList<>();
            for (long patientId : patients) {
                Callable<Object> attempt = () -> {
                    try {
                        return bookings.book(patientId, sessionId).getAppointmentNumber();
                    } catch (BookingException e) {
                        return e.getReason();
                    }
                };
                results.add(pool.submit(attempt));
            }

            List<Object> outcomes = new ArrayList<>();
            for (Future<Object> result : results) {
                outcomes.add(result.get());
            }

            Set<Integer> numbers = outcomes.stream()
                    .filter(Integer.class::isInstance)
                    .map(Integer.class::cast)
                    .collect(Collectors.toSet());
            long fullRejections = outcomes.stream()
                    .filter(o -> o == Reason.SESSION_FULL)
                    .count();

            assertThat(numbers).containsExactlyInAnyOrder(1, 2, 3);
            assertThat(fullRejections).isEqualTo(requests - capacity);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void samePatientCannotHoldTwoActiveBookingsInOneSession() {
        long sessionId = createSession("physical", LocalTime.of(9, 0), 5, 10, 0);
        clock.setTo(ZonedDateTime.of(SESSION_DATE.minusDays(1), LocalTime.of(9, 0), COLOMBO));
        long patientId = createPatient();

        bookings.book(patientId, sessionId);

        assertThatThrownBy(() -> bookings.book(patientId, sessionId))
                .isInstanceOfSatisfying(BookingException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.ALREADY_BOOKED));
    }

    @Test
    void physicalBookingClosesOneHourBeforeStart() {
        long sessionId = createSession("physical", LocalTime.of(9, 0), 5, 10, 0);
        long patientId = createPatient();

        clock.setTo(ZonedDateTime.of(SESSION_DATE, LocalTime.of(7, 59), COLOMBO));
        assertThat(bookings.book(patientId, sessionId).getAppointmentNumber()).isEqualTo(1);

        clock.setTo(ZonedDateTime.of(SESSION_DATE, LocalTime.of(8, 0), COLOMBO));
        assertThatThrownBy(() -> bookings.book(createPatient(), sessionId))
                .isInstanceOfSatisfying(BookingException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.BOOKING_CLOSED));
    }

    @Test
    void onlineBookingClosesThirtyMinutesBeforeStart() {
        long sessionId = createSession("online", LocalTime.of(9, 0), 5, 10, 0);

        clock.setTo(ZonedDateTime.of(SESSION_DATE, LocalTime.of(8, 29), COLOMBO));
        assertThat(bookings.book(createPatient(), sessionId).getAppointmentNumber()).isEqualTo(1);

        clock.setTo(ZonedDateTime.of(SESSION_DATE, LocalTime.of(8, 30), COLOMBO));
        assertThatThrownBy(() -> bookings.book(createPatient(), sessionId))
                .isInstanceOfSatisfying(BookingException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.BOOKING_CLOSED));
    }

    @Test
    void estimatedStartIncludesNumberSlotDurationAndDelay() {
        ClinicSession session = sessions.findById(
                createSession("physical", LocalTime.of(9, 0), 5, 10, 5)).orElseThrow();

        ZonedDateTime estimate = bookings.estimatedStart(session, 3);

        // 09:00 + (3 - 1) x 10 minutes + 5 minutes delay = 09:25
        assertThat(estimate.toLocalTime()).isEqualTo(LocalTime.of(9, 25));
    }

    @Test
    void concurrentDuplicateBookingsForSamePatientAllowOnlyOne() throws Exception {
        int attempts = 5;
        long sessionId = createSession("physical", LocalTime.of(9, 0), 10, 10, 0);
        clock.setTo(ZonedDateTime.of(SESSION_DATE.minusDays(1), LocalTime.of(9, 0), COLOMBO));
        long patientId = createPatient();

        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        try {
            List<Future<Object>> results = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                Callable<Object> attempt = () -> {
                    try {
                        return bookings.book(patientId, sessionId).getAppointmentNumber();
                    } catch (BookingException e) {
                        return e.getReason();
                    }
                };
                results.add(pool.submit(attempt));
            }

            List<Object> outcomes = new ArrayList<>();
            for (Future<Object> result : results) {
                outcomes.add(result.get());
            }

            long successes = outcomes.stream().filter(Integer.class::isInstance).count();
            long duplicates = outcomes.stream()
                    .filter(o -> o == Reason.ALREADY_BOOKED)
                    .count();

            assertThat(successes).isEqualTo(1);
            assertThat(duplicates).isEqualTo(attempts - 1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void cancelledAppointmentDoesNotBlockRebookingInSameSession() {
        long sessionId = createSession("physical", LocalTime.of(9, 0), 5, 10, 0);
        clock.setTo(ZonedDateTime.of(SESSION_DATE.minusDays(1), LocalTime.of(9, 0), COLOMBO));
        long patientId = createPatient();

        Appointment first = bookings.book(patientId, sessionId);
        jdbc.update("update appointments set status = 'cancelled' where id = ?", first.getId());

        Appointment rebooked = bookings.book(patientId, sessionId);

        assertThat(rebooked.getAppointmentNumber()).isEqualTo(2);
    }

    @Test
    void arrivedAndInConsultationStillCountAsActiveForDuplicateRule() {
        long sessionId = createSession("physical", LocalTime.of(9, 0), 5, 10, 0);
        clock.setTo(ZonedDateTime.of(SESSION_DATE.minusDays(1), LocalTime.of(9, 0), COLOMBO));
        long patientId = createPatient();
        Appointment first = bookings.book(patientId, sessionId);

        jdbc.update("update appointments set status = 'arrived' where id = ?", first.getId());
        assertThatThrownBy(() -> bookings.book(patientId, sessionId))
                .isInstanceOfSatisfying(BookingException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.ALREADY_BOOKED));

        jdbc.update("update appointments set status = 'in_consultation' where id = ?", first.getId());
        assertThatThrownBy(() -> bookings.book(patientId, sessionId))
                .isInstanceOfSatisfying(BookingException.class,
                        e -> assertThat(e.getReason()).isEqualTo(Reason.ALREADY_BOOKED));

        jdbc.update("update appointments set status = 'completed' where id = ?", first.getId());
        assertThat(bookings.book(patientId, sessionId).getAppointmentNumber()).isEqualTo(2);
    }

    @Test
    void databaseIndexRejectsSecondActiveBookingForSamePatient() {
        long sessionId = createSession("physical", LocalTime.of(9, 0), 5, 10, 0);
        clock.setTo(ZonedDateTime.of(SESSION_DATE.minusDays(1), LocalTime.of(9, 0), COLOMBO));
        long patientId = createPatient();
        bookings.book(patientId, sessionId);

        assertThatThrownBy(() -> jdbc.update("""
                insert into appointments (patient_id, session_id, appointment_number,
                    booking_reference, status)
                values (?, ?, 99, ?, 'booked')
                """, patientId, sessionId, "BK-TEST-" + UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void unknownPatientIsNotReportedAsAlreadyBooked() {
        long sessionId = createSession("physical", LocalTime.of(9, 0), 5, 10, 0);
        clock.setTo(ZonedDateTime.of(SESSION_DATE.minusDays(1), LocalTime.of(9, 0), COLOMBO));

        assertThatThrownBy(() -> bookings.book(Long.MAX_VALUE, sessionId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .isNotInstanceOf(BookingException.class);
    }

    private long createSession(String type, LocalTime start, int maxPatients,
            int minutesPerPatient, int delayMinutes) {
        long roomId = jdbc.queryForObject(
                "insert into rooms (room_number, location) values (?, ?) returning id",
                Long.class, "R-" + UUID.randomUUID(), "Test");
        long doctorId = createDoctor();
        return jdbc.queryForObject("""
                insert into sessions (doctor_id, room_id, session_date, start_time, end_time,
                    session_type, max_patients, minutes_per_patient, delay_minutes)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                """, Long.class,
                doctorId, roomId, SESSION_DATE, start, start.plusHours(2),
                type, maxPatients, minutesPerPatient, delayMinutes);
    }

    private long createDoctor() {
        long userId = jdbc.queryForObject("""
                insert into users (email_ciphertext, email_hmac, password_hash, role)
                values (?, ?, ?, 'DOCTOR') returning id
                """, Long.class,
                "test-ciphertext", "hmac-" + UUID.randomUUID(), "test-hash");
        long specialisationId = jdbc.queryForObject(
                "insert into specialisations (name) values (?) returning id", Long.class,
                "Spec-" + UUID.randomUUID());
        return jdbc.queryForObject("""
                insert into doctors (user_id, specialisation_id, display_name, slmc_number)
                values (?, ?, ?, ?) returning id
                """, Long.class,
                userId, specialisationId, "Test Doctor", "SLMC-" + UUID.randomUUID());
    }

    private long createPatient() {
        long userId = jdbc.queryForObject("""
                insert into users (email_ciphertext, email_hmac, password_hash, role)
                values (?, ?, ?, 'CUSTOMER') returning id
                """, Long.class,
                "test-ciphertext", "hmac-" + UUID.randomUUID(), "test-hash");
        return jdbc.queryForObject(
                "insert into patients (user_id, full_name_ciphertext) values (?, ?) returning id",
                Long.class, userId, "test-ciphertext");
    }

    /** A clock whose instant the test controls. */
    static final class MutableClock extends Clock {

        private Instant instant = Instant.parse("2031-01-01T00:00:00Z");

        void setTo(ZonedDateTime time) {
            this.instant = time.toInstant();
        }

        @Override
        public ZoneId getZone() {
            return COLOMBO;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    @TestConfiguration
    static class FixedClockConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }
}
