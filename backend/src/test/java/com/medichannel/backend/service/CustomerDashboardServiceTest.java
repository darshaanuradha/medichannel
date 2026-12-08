package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.CustomerDashboardResponse;
import com.medichannel.backend.entity.Appointment;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.NotificationRepository;
import com.medichannel.backend.repository.UserRepository;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;

class CustomerDashboardServiceTest {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    // Fixed now: 2026-12-12 18:00:00 +05:30
    private static final Clock FIXED_CLOCK = Clock.fixed(
            ZonedDateTime.of(2026, 12, 12, 18, 0, 0, 0, COLOMBO).toInstant(),
            COLOMBO);

    private UserRepository userRepository;
    private AppointmentRepository appointmentRepository;
    private NotificationRepository notificationRepository;
    private CustomerDashboardService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        appointmentRepository = mock(AppointmentRepository.class);
        notificationRepository = mock(NotificationRepository.class);
        service = new CustomerDashboardService(
                userRepository, appointmentRepository, notificationRepository, FIXED_CLOCK);

        when(appointmentRepository.countWaitingPatientsBetween(any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(0L);
        when(notificationRepository.countByUserIdAndReadFalse(any())).thenReturn(0L);
        when(notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(any(), any()))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 3), 0));
    }

    @Test
    void calculatesExactAggregatesConsultedDoctorsAndRecentActivityFromFixtures() throws Exception {
        User customer = createUser(42L, "CUSTOMER", true);
        when(userRepository.findById(42L)).thenReturn(Optional.of(customer));

        Appointment completedDoc10A = createAppointment(
                101L, 10L, "Dr. Ten", LocalDate.of(2026, 12, 1), LocalTime.of(9, 0), LocalTime.of(11, 0),
                "PHYSICAL", "COMPLETED", "COMPLETED", 1, OffsetDateTime.parse("2026-11-30T10:00:00+05:30"));
        Appointment completedDoc10B = createAppointment(
                102L, 10L, "Dr. Ten", LocalDate.of(2026, 12, 5), LocalTime.of(9, 0), LocalTime.of(11, 0),
                "ONLINE", "COMPLETED", "COMPLETED", 2, OffsetDateTime.parse("2026-12-04T10:00:00+05:30"));
        Appointment completedDoc11 = createAppointment(
                103L, 11L, "Dr. Eleven", LocalDate.of(2026, 12, 8), LocalTime.of(14, 0), LocalTime.of(16, 0),
                "PHYSICAL", "COMPLETED", "COMPLETED", 3, OffsetDateTime.parse("2026-12-07T10:00:00+05:30"));
        Appointment upcomingDoc12 = createAppointment(
                104L, 12L, "Dr. Twelve", LocalDate.of(2026, 12, 15), LocalTime.of(18, 0), LocalTime.of(20, 0),
                "ONLINE", "OPEN", "BOOKED", 4, OffsetDateTime.parse("2026-12-11T10:00:00+05:30"));
        Appointment cancelledDoc13 = createAppointment(
                105L, 13L, "Dr. Thirteen", LocalDate.of(2026, 12, 16), LocalTime.of(18, 0), LocalTime.of(20, 0),
                "PHYSICAL", "OPEN", "CANCELLED", 5, OffsetDateTime.parse("2026-12-12T08:00:00+05:30"));
        Appointment noShowDoc14 = createAppointment(
                106L, 14L, "Dr. Fourteen", LocalDate.of(2026, 12, 10), LocalTime.of(10, 0), LocalTime.of(12, 0),
                "PHYSICAL", "COMPLETED", "NO_SHOW", 6, OffsetDateTime.parse("2026-12-12T09:00:00+05:30"));

        when(appointmentRepository.findAllDetailedByPatientUserId(42L)).thenReturn(List.of(
                completedDoc10A,
                completedDoc10B,
                completedDoc11,
                upcomingDoc12,
                cancelledDoc13,
                noShowDoc14));

        Notification n1 = new Notification();
        setId(n1, 701L);
        n1.setNotificationType("APPOINTMENT_CALLED");
        n1.setMessage("Your turn.");
        n1.setRead(false);
        n1.setCreatedAt(OffsetDateTime.parse("2026-12-12T17:55:00+05:30"));
        when(notificationRepository.countByUserIdAndReadFalse(42L)).thenReturn(2L);
        when(notificationRepository.findByUserIdOrderByCreatedAtDescIdDesc(eq(42L), any()))
                .thenReturn(new PageImpl<>(List.of(n1), PageRequest.of(0, 3), 2));

        CustomerDashboardResponse result = service.getMyDashboard(42L);

        assertEquals(6L, result.totalAppointments());
        assertEquals(1L, result.upcomingAppointments());
        assertEquals(3L, result.completedAppointments());
        assertEquals(1L, result.cancelledAppointments());
        // Only Dr. 10 (deduplicated) + Dr. 11 have COMPLETED consultations
        assertEquals(2L, result.consultedDoctors());
        assertEquals(2L, result.unreadNotifications());
        assertEquals(1, result.upcomingPreview().size());
        assertEquals(104L, result.upcomingPreview().get(0).appointmentId());
        // Recent appointments capped at 5 and ordered newest bookedAt first
        assertEquals(5, result.recentAppointments().size());
        assertEquals(106L, result.recentAppointments().get(0).appointmentId());
        assertEquals(105L, result.recentAppointments().get(1).appointmentId());
        assertEquals(1, result.recentNotifications().size());
    }

    @Test
    void enforcesDateTimeBoundariesAndTerminalSessionStatusesForUpcomingCount() throws Exception {
        User customer = createUser(42L, "CUSTOMER", true);
        when(userRepository.findById(42L)).thenReturn(Optional.of(customer));

        // Now is 18:00:00.
        // 1) Ends at 18:00:01 -> upcoming
        Appointment oneSecFuture = createAppointment(
                201L, 10L, "Dr. A", LocalDate.of(2026, 12, 12), LocalTime.of(16, 0), LocalTime.of(18, 0, 1),
                "PHYSICAL", "OPEN", "BOOKED", 1, OffsetDateTime.parse("2026-12-12T10:00:00+05:30"));
        // 2) Ends at exact 18:00:00 -> NOT upcoming
        Appointment exactBoundary = createAppointment(
                202L, 10L, "Dr. A", LocalDate.of(2026, 12, 12), LocalTime.of(16, 0), LocalTime.of(18, 0, 0),
                "PHYSICAL", "OPEN", "BOOKED", 2, OffsetDateTime.parse("2026-12-12T10:01:00+05:30"));
        // 3) Past end time (17:59:59) but session IN_PROGRESS -> upcoming
        Appointment runningOvertime = createAppointment(
                203L, 11L, "Dr. B", LocalDate.of(2026, 12, 12), LocalTime.of(16, 0), LocalTime.of(17, 59, 59),
                "ONLINE", "IN_PROGRESS", "ARRIVED", 3, OffsetDateTime.parse("2026-12-12T10:02:00+05:30"));
        // 4) Future date, BOOKED appointment, but session CANCELLED -> NOT upcoming
        Appointment cancelledSession = createAppointment(
                204L, 12L, "Dr. C", LocalDate.of(2026, 12, 20), LocalTime.of(10, 0), LocalTime.of(12, 0),
                "PHYSICAL", "CANCELLED", "BOOKED", 1, OffsetDateTime.parse("2026-12-12T10:03:00+05:30"));

        when(appointmentRepository.findAllDetailedByPatientUserId(42L))
                .thenReturn(List.of(oneSecFuture, exactBoundary, runningOvertime, cancelledSession));

        CustomerDashboardResponse result = service.getMyDashboard(42L);
        assertEquals(4L, result.totalAppointments());
        assertEquals(2L, result.upcomingAppointments());
        assertEquals(List.of(201L, 203L), result.upcomingPreview().stream()
                .map(item -> item.appointmentId())
                .toList());
    }

    @Test
    void returnsZeroCountsAndEmptyListsForNewCustomerWithNoHistory() throws Exception {
        User emptyCustomer = createUser(42L, "CUSTOMER", true);
        when(userRepository.findById(42L)).thenReturn(Optional.of(emptyCustomer));
        when(appointmentRepository.findAllDetailedByPatientUserId(42L)).thenReturn(List.of());

        CustomerDashboardResponse result = service.getMyDashboard(42L);
        assertEquals(0L, result.totalAppointments());
        assertEquals(0L, result.upcomingAppointments());
        assertEquals(0L, result.completedAppointments());
        assertEquals(0L, result.cancelledAppointments());
        assertEquals(0L, result.consultedDoctors());
        assertEquals(0L, result.unreadNotifications());
        assertTrue(result.upcomingPreview().isEmpty());
        assertTrue(result.recentAppointments().isEmpty());
        assertTrue(result.recentNotifications().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "DOCTOR", "MANAGER"})
    void deniesNonCustomerInactiveAndMissingUsers(String role) throws Exception {
        User nonCustomer = createUser(99L, role, true);
        User inactiveCustomer = createUser(44L, "CUSTOMER", false);

        when(userRepository.findById(99L)).thenReturn(Optional.of(nonCustomer));
        when(userRepository.findById(44L)).thenReturn(Optional.of(inactiveCustomer));
        when(userRepository.findById(404L)).thenReturn(Optional.empty());

        assertThrows(AccessDeniedException.class, () -> service.getMyDashboard(99L));
        assertThrows(AccessDeniedException.class, () -> service.getMyDashboard(44L));
        assertThrows(AccessDeniedException.class, () -> service.getMyDashboard(404L));
        verify(appointmentRepository, never()).findAllDetailedByPatientUserId(any());
    }

    private static User createUser(Long id, String role, boolean active) throws Exception {
        User user = new User();
        setId(user, id);
        user.setRole(role);
        user.setActive(active);
        return user;
    }

    private static Appointment createAppointment(
            Long appointmentId,
            Long doctorId,
            String doctorName,
            LocalDate sessionDate,
            LocalTime startTime,
            LocalTime endTime,
            String sessionType,
            String sessionStatus,
            String appointmentStatus,
            int number,
            OffsetDateTime bookedAt) throws Exception {
        Specialisation spec = new Specialisation();
        spec.setName("Cardiology");

        Doctor doctor = new Doctor();
        setId(doctor, doctorId);
        doctor.setDisplayName(doctorName);
        doctor.setSpecialisation(spec);

        Room room = new Room();
        room.setRoomNumber("R-101");
        room.setLocation("Floor 1");

        Session session = new Session();
        setId(session, appointmentId + 100);
        session.setDoctor(doctor);
        session.setRoom("PHYSICAL".equals(sessionType) ? room : null);
        session.setSessionDate(sessionDate);
        session.setStartTime(startTime);
        session.setEndTime(endTime);
        session.setSessionType(sessionType);
        session.setStatus(sessionStatus);
        session.setMinutesPerPatient(15);
        session.setFee(new BigDecimal("3500.00"));
        session.setDelayMinutes(0);
        session.setCurrentAppointmentNumber("IN_PROGRESS".equals(sessionStatus) ? 1 : 0);

        Appointment appointment = new Appointment();
        setId(appointment, appointmentId);
        appointment.setSession(session);
        appointment.setAppointmentNumber(number);
        appointment.setBookingReference("MC-REF-" + appointmentId);
        appointment.setStatus(appointmentStatus);
        appointment.setPaymentStatus("PENDING");
        appointment.setBookedAt(bookedAt);
        return appointment;
    }

    private static void setId(Object entity, Long id) throws Exception {
        Field idField = entity.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(entity, id);
    }
}
