package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.CustomerDashboardResponse;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.Notification;
import com.medichannel.backend.entity.Patient;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.AppointmentRepository.AppointmentHistoryProjection;
import com.medichannel.backend.repository.NotificationRepository;
import com.medichannel.backend.repository.PatientRepository;
import com.medichannel.backend.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

class CustomerDashboardServiceTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2026-12-10T04:00:00Z"),
            CustomerDashboardService.COLOMBO_ZONE);

    @Test
    void rejectsNonCustomerOrInactiveUser() {
        UserRepository userRepo = mock(UserRepository.class);
        PatientRepository patientRepo = mock(PatientRepository.class);
        AppointmentRepository appointmentRepo = mock(AppointmentRepository.class);
        NotificationRepository notificationRepo = mock(NotificationRepository.class);

        User doctorUser = new User();
        doctorUser.setRole("DOCTOR");
        doctorUser.setAccountStatus(AccountStatus.ACTIVE);
        when(userRepo.findById(5L)).thenReturn(Optional.of(doctorUser));

        CustomerDashboardService service = new CustomerDashboardService(
                userRepo, patientRepo, appointmentRepo, notificationRepo, FIXED_CLOCK);

        assertThrows(AccessDeniedException.class, () -> service.getMyDashboard(5L));
    }

    @Test
    void returnsZeroAppointmentCountsWhenPatientProfileMissing() {
        UserRepository userRepo = mock(UserRepository.class);
        PatientRepository patientRepo = mock(PatientRepository.class);
        AppointmentRepository appointmentRepo = mock(AppointmentRepository.class);
        NotificationRepository notificationRepo = mock(NotificationRepository.class);

        User customer = activeCustomer(10L);
        when(userRepo.findById(10L)).thenReturn(Optional.of(customer));
        when(patientRepo.findByUserId(10L)).thenReturn(Optional.empty());
        when(notificationRepo.countByUserIdAndReadFalse(10L)).thenReturn(2L);
        when(notificationRepo.findByUserIdOrderByCreatedAtDescIdDesc(eq(10L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        CustomerDashboardService service = new CustomerDashboardService(
                userRepo, patientRepo, appointmentRepo, notificationRepo, FIXED_CLOCK);

        CustomerDashboardResponse response = service.getMyDashboard(10L);
        assertEquals(0, response.totalAppointments());
        assertEquals(0, response.upcomingAppointments());
        assertEquals(2, response.unreadNotifications());
    }

    @Test
    void calculatesMetricsAndPreviewsFromOwnedAppointmentsAndNotifications() {
        UserRepository userRepo = mock(UserRepository.class);
        PatientRepository patientRepo = mock(PatientRepository.class);
        AppointmentRepository appointmentRepo = mock(AppointmentRepository.class);
        NotificationRepository notificationRepo = mock(NotificationRepository.class);

        User customer = activeCustomer(10L);
        Patient patient = new Patient();
        ReflectionTestUtils.setField(patient, "id", 99L);

        AppointmentHistoryProjection upcoming = mockProjection(
                101L, "MC-101", 20L, 30L, "Dr. Silva", "Cardiology",
                LocalDate.of(2026, 12, 12), LocalTime.of(10, 0), LocalTime.of(12, 0),
                "ONLINE", "OPEN", "BOOKED", "PENDING", 3, 2);
        AppointmentHistoryProjection completed = mockProjection(
                102L, "MC-102", 21L, 31L, "Dr. Perera", "Dermatology",
                LocalDate.of(2026, 12, 1), LocalTime.of(9, 0), LocalTime.of(11, 0),
                "PHYSICAL", "COMPLETED", "COMPLETED", "PAID", 1, 0);
        AppointmentHistoryProjection cancelled = mockProjection(
                103L, "MC-103", 22L, 32L, "Dr. Fernando", "ENT",
                LocalDate.of(2026, 12, 15), LocalTime.of(14, 0), LocalTime.of(16, 0),
                "PHYSICAL", "OPEN", "CANCELLED", "PENDING", 2, 0);

        Notification notif = new Notification(
                10L, "QUEUE_CALL", "Your number is coming up", false,
                OffsetDateTime.of(2026, 12, 10, 8, 0, 0, 0, ZoneOffset.UTC));
        notif.setId(500L);

        when(userRepo.findById(10L)).thenReturn(Optional.of(customer));
        when(patientRepo.findByUserId(10L)).thenReturn(Optional.of(patient));
        when(appointmentRepo.findByPatientIdOrderByBookedAtDescIdDesc(eq(99L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(upcoming, completed, cancelled)));
        when(notificationRepo.countByUserIdAndReadFalse(10L)).thenReturn(1L);
        when(notificationRepo.findByUserIdOrderByCreatedAtDescIdDesc(eq(10L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(notif)));

        CustomerDashboardService service = new CustomerDashboardService(
                userRepo, patientRepo, appointmentRepo, notificationRepo, FIXED_CLOCK);

        CustomerDashboardResponse response = service.getMyDashboard(10L);
        assertEquals(3, response.totalAppointments());
        assertEquals(1, response.upcomingAppointments());
        assertEquals(1, response.completedAppointments());
        assertEquals(1, response.cancelledAppointments());
        assertEquals(2, response.consultedDoctors());
        assertEquals(1, response.unreadNotifications());
        assertEquals(1, response.upcomingPreview().size());
        assertEquals(101L, response.upcomingPreview().getFirst().appointmentId());
        assertEquals(1, response.recentNotifications().size());
        assertEquals(500L, response.recentNotifications().getFirst().notificationId());
    }

    private static User activeCustomer(Long id) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setRole("CUSTOMER");
        user.setAccountStatus(AccountStatus.ACTIVE);
        return user;
    }

    private static AppointmentHistoryProjection mockProjection(
            Long appointmentId,
            String ref,
            Long sessionId,
            Long doctorId,
            String doctorName,
            String specialisation,
            LocalDate date,
            LocalTime start,
            LocalTime end,
            String type,
            String sessionStatus,
            String appointmentStatus,
            String paymentStatus,
            int number,
            int ahead) {
        AppointmentHistoryProjection p = mock(AppointmentHistoryProjection.class);
        when(p.getAppointmentId()).thenReturn(appointmentId);
        when(p.getBookingReference()).thenReturn(ref);
        when(p.getSessionId()).thenReturn(sessionId);
        when(p.getDoctorId()).thenReturn(doctorId);
        when(p.getDoctorName()).thenReturn(doctorName);
        when(p.getSpecialisationName()).thenReturn(specialisation);
        when(p.getSessionDate()).thenReturn(date);
        when(p.getStartTime()).thenReturn(start);
        when(p.getEndTime()).thenReturn(end);
        when(p.getSessionType()).thenReturn(type);
        when(p.getSessionStatus()).thenReturn(sessionStatus);
        when(p.getAppointmentStatus()).thenReturn(appointmentStatus);
        when(p.getPaymentStatus()).thenReturn(paymentStatus);
        when(p.getAppointmentNumber()).thenReturn(number);
        when(p.getMinutesPerPatient()).thenReturn(15);
        when(p.getDelayMinutes()).thenReturn(0);
        when(p.getFee()).thenReturn(BigDecimal.valueOf(2500));
        when(p.getPatientsAhead()).thenReturn(ahead);
        when(p.getBookedAt()).thenReturn(OffsetDateTime.of(2026, 12, 1, 9, 0, 0, 0, ZoneOffset.UTC));
        return p;
    }
}
