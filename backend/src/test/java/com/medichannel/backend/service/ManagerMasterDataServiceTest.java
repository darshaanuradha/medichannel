package com.medichannel.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.medichannel.backend.dto.CreateManagerDoctorRequest;
import com.medichannel.backend.dto.EligibleDoctorUserResponse;
import com.medichannel.backend.dto.ManagerDoctorResponse;
import com.medichannel.backend.dto.ManagerRoomRequest;
import com.medichannel.backend.dto.ManagerRoomResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.dto.UpdateManagerDoctorRequest;
import com.medichannel.backend.entity.AccountStatus;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.entity.User;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.exception.ResourceConflictException;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.RoomRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import com.medichannel.backend.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ManagerMasterDataServiceTest {

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private SpecialisationRepository specialisationRepository;

    @Mock
    private StaffDisplayNameEncryptionService displayNameEncryptionService;

    private ManagerRoomService roomService;
    private ManagerDoctorService doctorService;

    @BeforeEach
    void setUp() {
        roomService = new ManagerRoomService(roomRepository);
        doctorService = new ManagerDoctorService(
                doctorRepository,
                userRepository,
                specialisationRepository,
                displayNameEncryptionService);
    }

    @Test
    void roomCreateUpdateStatusAndDuplicateConflictAreEnforced() {
        Room saved = new Room();
        ReflectionTestUtils.setField(saved, "id", 1L);
        saved.setRoomNumber("R-201");
        saved.setLocation("Level 2");
        saved.setActive(true);

        when(roomRepository.existsByRoomNumberIgnoreCase("R-201")).thenReturn(false);
        when(roomRepository.saveAndFlush(any(Room.class))).thenReturn(saved);

        ManagerRoomResponse created = roomService.create(new ManagerRoomRequest("R-201", "Level 2", null));
        assertEquals(1L, created.id());
        assertEquals("R-201", created.roomNumber());
        assertTrue(created.active());

        when(roomRepository.existsByRoomNumberIgnoreCase("R-201")).thenReturn(true);
        ResourceConflictException duplicate = assertThrows(
                ResourceConflictException.class,
                () -> roomService.create(new ManagerRoomRequest("R-201", "Wing B", true)));
        assertEquals("A room with this number already exists", duplicate.getFieldErrors().get("roomNumber"));

        when(roomRepository.findById(1L)).thenReturn(Optional.of(saved));
        when(roomRepository.existsByRoomNumberIgnoreCaseAndIdNot("R-202", 1L)).thenReturn(false);
        ManagerRoomResponse updated = roomService.update(1L, new ManagerRoomRequest("R-202", "Wing B", false));
        assertEquals("R-202", updated.roomNumber());
        assertFalse(updated.active());

        ManagerRoomResponse deactivated = roomService.updateStatus(1L, true);
        assertTrue(deactivated.active());

        when(roomRepository.findFiltered(false, false, false, "%", PageRequest.of(0, 10)))
                .thenReturn(new PageImpl<>(List.of(saved)));
        PageResponse<ManagerRoomResponse> page = roomService.list(0, 10, null, null);
        assertEquals(1, page.content().size());
    }

    @Test
    void doctorCreateValidatesRoleDuplicateLinkActiveSpecialisationAndSlmc() {
        User doctorUser = new User();
        ReflectionTestUtils.setField(doctorUser, "id", 10L);
        doctorUser.setRole("DOCTOR");
        doctorUser.setAccountStatus(AccountStatus.ACTIVE);
        doctorUser.setDisplayNameCiphertext("enc-name");

        Specialisation activeSpec = new Specialisation();
        ReflectionTestUtils.setField(activeSpec, "id", 2L);
        activeSpec.setName("Cardiology");
        activeSpec.setActive(true);

        Specialisation inactiveSpec = new Specialisation();
        ReflectionTestUtils.setField(inactiveSpec, "id", 3L);
        inactiveSpec.setName("Legacy");
        inactiveSpec.setActive(false);

        when(userRepository.findEligibleDoctorUsers(List.of(AccountStatus.ACTIVE, AccountStatus.PENDING_ACTIVATION)))
                .thenReturn(List.of(doctorUser));
        when(displayNameEncryptionService.decrypt(10L, "enc-name")).thenReturn("Dr Silva");
        List<EligibleDoctorUserResponse> eligible = doctorService.listEligibleUsers();
        assertEquals(1, eligible.size());
        assertEquals("Dr Silva", eligible.get(0).displayName());

        when(userRepository.findById(10L)).thenReturn(Optional.of(doctorUser));
        when(doctorRepository.existsByUserId(10L)).thenReturn(false);
        when(specialisationRepository.findById(3L)).thenReturn(Optional.of(inactiveSpec));

        InvalidRequestException inactiveError = assertThrows(
                InvalidRequestException.class,
                () -> doctorService.create(new CreateManagerDoctorRequest(
                        10L, 3L, "Dr Silva", "SLMC-1", "MBBS", new BigDecimal("2500.00"), null, true)));
        assertEquals("Selected specialisation must be active",
                inactiveError.getFieldErrors().get("specialisationId"));

        when(specialisationRepository.findById(2L)).thenReturn(Optional.of(activeSpec));
        when(doctorRepository.existsBySlmcNumberIgnoreCase("SLMC-1")).thenReturn(false);
        when(doctorRepository.saveAndFlush(any(Doctor.class))).thenAnswer(invocation -> {
            Doctor doc = invocation.getArgument(0);
            ReflectionTestUtils.setField(doc, "id", 15L);
            return doc;
        });

        ManagerDoctorResponse created = doctorService.create(new CreateManagerDoctorRequest(
                10L, 2L, "Dr Silva", "SLMC-1", "MBBS", new BigDecimal("2500.00"), "Bio", null));
        assertEquals(15L, created.id());
        assertEquals("Cardiology", created.specialisationName());
        assertTrue(created.active());

        when(doctorRepository.existsByUserId(10L)).thenReturn(true);
        assertThrows(ResourceConflictException.class, () -> doctorService.create(new CreateManagerDoctorRequest(
                10L, 2L, "Dr Silva", "SLMC-2", "MBBS", new BigDecimal("2500.00"), null, true)));
    }

    @Test
    void doctorUpdateAllowsUnchangedInactiveSpecialisationAndTogglesStatusWithoutDeleting() {
        Doctor existing = new Doctor();
        ReflectionTestUtils.setField(existing, "id", 15L);
        existing.setUserId(10L);
        existing.setSpecialisationId(3L);
        existing.setDisplayName("Dr Silva");
        existing.setSlmcNumber("SLMC-1");
        existing.setConsultationFee(new BigDecimal("2500.00"));
        existing.setActive(true);

        Specialisation inactiveCurrent = new Specialisation();
        ReflectionTestUtils.setField(inactiveCurrent, "id", 3L);
        inactiveCurrent.setName("Legacy");
        inactiveCurrent.setActive(false);

        when(doctorRepository.findById(15L)).thenReturn(Optional.of(existing));
        when(specialisationRepository.findById(3L)).thenReturn(Optional.of(inactiveCurrent));
        when(doctorRepository.existsBySlmcNumberIgnoreCaseAndIdNot("SLMC-1", 15L)).thenReturn(false);
        when(doctorRepository.saveAndFlush(existing)).thenReturn(existing);

        ManagerDoctorResponse updated = doctorService.update(15L, new UpdateManagerDoctorRequest(
                3L, "Dr Silva Updated", "SLMC-1", "MD", new BigDecimal("3000.00"), null, true));
        assertEquals("Dr Silva Updated", updated.displayName());
        assertEquals("Legacy", updated.specialisationName());

        ManagerDoctorResponse deactivated = doctorService.updateStatus(15L, false);
        assertFalse(deactivated.active());
        verify(doctorRepository, org.mockito.Mockito.never()).delete(any());
        verify(doctorRepository, org.mockito.Mockito.never()).deleteById(any());
    }
}
