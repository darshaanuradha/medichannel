package com.medichannel.backend.service;

import com.medichannel.backend.dto.PublicDoctorDiscoveryItemResponse;
import com.medichannel.backend.dto.PublicDoctorSearchResponse;
import com.medichannel.backend.dto.PublicSessionDetailResponse;
import com.medichannel.backend.dto.PublicSessionSummaryResponse;
import com.medichannel.backend.dto.PublicSpecialisationResponse;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.SessionRepository;
import com.medichannel.backend.repository.SpecialisationRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PublicDiscoveryService {

    public static final ZoneId COLOMBO_ZONE = ZoneId.of("Asia/Colombo");
    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 10;
    public static final int MAX_PAGE_SIZE = 50;

    private static final int PHYSICAL_CUTOFF_MINUTES = 60;
    private static final int ONLINE_CUTOFF_MINUTES = 30;
    private static final Set<String> ELIGIBLE_STATUSES = Set.of("SCHEDULED", "OPEN");
    private static final DateTimeFormatter STRICT_ISO_DATE =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    private final DoctorRepository doctorRepository;
    private final SessionRepository sessionRepository;
    private final SpecialisationRepository specialisationRepository;
    private final Clock clock;

    @Autowired
    public PublicDiscoveryService(
            DoctorRepository doctorRepository,
            SessionRepository sessionRepository,
            SpecialisationRepository specialisationRepository) {
        this(
                doctorRepository,
                sessionRepository,
                specialisationRepository,
                Clock.system(COLOMBO_ZONE));
    }

    public PublicDiscoveryService(
            DoctorRepository doctorRepository,
            SessionRepository sessionRepository,
            SpecialisationRepository specialisationRepository,
            Clock clock) {
        this.doctorRepository = Objects.requireNonNull(doctorRepository);
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.specialisationRepository = Objects.requireNonNull(specialisationRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public List<PublicSpecialisationResponse> listActiveSpecialisations() {
        return specialisationRepository.findByActiveTrueOrderByNameAsc()
                .stream()
                .map(spec -> new PublicSpecialisationResponse(
                        spec.getId(),
                        spec.getName(),
                        spec.getDescription()))
                .toList();
    }

    @Transactional(readOnly = true)
    public PublicDoctorSearchResponse searchDoctors(
            String name,
            String specialisation,
            String date,
            String sessionType,
            Integer pageParam,
            Integer sizeParam,
            String sortParam) {

        int page = pageParam == null ? DEFAULT_PAGE : pageParam;
        int size = sizeParam == null ? DEFAULT_SIZE : sizeParam;
        if (page < 0) {
            throw new InvalidDiscoveryFilterException("Page index must be 0 or greater");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidDiscoveryFilterException(
                    "Page size must be between 1 and " + MAX_PAGE_SIZE);
        }

        String normalizedName = normalizeOptionalText(name, 100, "Doctor name filter");
        String normalizedSpecialisation =
                normalizeOptionalText(specialisation, 150, "Specialisation filter");
        LocalDate filterDate = parseOptionalDate(date);
        String normalizedSessionType = normalizeOptionalSessionType(sessionType);
        Comparator<Doctor> sortComparator = resolveSortComparator(sortParam);

        ZonedDateTime nowColombo = ZonedDateTime.now(clock).withZoneSameInstant(COLOMBO_ZONE);
        LocalDate todayColombo = nowColombo.toLocalDate();

        List<Doctor> activeDoctors = doctorRepository.findAllActiveWithActiveSpecialisation()
                .stream()
                .filter(doctor -> matchesName(doctor, normalizedName))
                .filter(doctor -> matchesSpecialisation(doctor.getSpecialisation(), normalizedSpecialisation))
                .sorted(sortComparator)
                .toList();

        if (activeDoctors.isEmpty()) {
            return emptyPage(page, size);
        }

        List<Long> doctorIds = activeDoctors.stream().map(Doctor::getId).toList();
        LocalDate queryFromDate = filterDate != null && filterDate.isAfter(todayColombo)
                ? filterDate
                : todayColombo;

        List<Session> rawSessions = sessionRepository.findEligibleSessionsForDoctors(
                doctorIds, queryFromDate, ELIGIBLE_STATUSES);

        Map<Long, List<Session>> sessionsByDoctor = new HashMap<>();
        for (Session session : rawSessions) {
            if (!isPubliclyEligibleSession(session, nowColombo)) {
                continue;
            }
            if (filterDate != null && !filterDate.equals(session.getSessionDate())) {
                continue;
            }
            if (normalizedSessionType != null
                    && !normalizedSessionType.equalsIgnoreCase(session.getSessionType())) {
                continue;
            }
            sessionsByDoctor
                    .computeIfAbsent(session.getDoctor().getId(), ignored -> new ArrayList<>())
                    .add(session);
        }

        boolean requireMatchingSessions = filterDate != null || normalizedSessionType != null;
        List<PublicDoctorDiscoveryItemResponse> matchedDoctors = new ArrayList<>();

        for (Doctor doctor : activeDoctors) {
            List<Session> nonOverlapping = removeOverlappingSessions(
                    sessionsByDoctor.getOrDefault(doctor.getId(), List.of()));
            if (requireMatchingSessions && nonOverlapping.isEmpty()) {
                continue;
            }

            List<PublicSessionSummaryResponse> sessionDtos = nonOverlapping.stream()
                    .map(session -> toSessionSummary(session, nowColombo))
                    .toList();

            Specialisation spec = doctor.getSpecialisation();
            matchedDoctors.add(new PublicDoctorDiscoveryItemResponse(
                    doctor.getId(),
                    doctor.getDisplayName(),
                    doctor.getSlmcNumber(),
                    spec.getId(),
                    spec.getName(),
                    doctor.getQualifications(),
                    doctor.getConsultationFee(),
                    doctor.getBio(),
                    sessionDtos));
        }

        long totalItems = matchedDoctors.size();
        int totalPages = totalItems == 0 ? 0 : (int) Math.ceil((double) totalItems / size);
        int fromIndex = page * size;
        List<PublicDoctorDiscoveryItemResponse> pageItems = fromIndex >= matchedDoctors.size()
                ? List.of()
                : matchedDoctors.subList(fromIndex, Math.min(fromIndex + size, matchedDoctors.size()));

        return new PublicDoctorSearchResponse(
                pageItems,
                page,
                size,
                totalItems,
                totalPages,
                page + 1 < totalPages,
                page > 0 && totalPages > 0);
    }

    @Transactional(readOnly = true)
    public PublicSessionDetailResponse getPublicSession(Long sessionId) {
        if (sessionId == null || sessionId <= 0) {
            throw new SessionNotFoundException();
        }

        Session session = sessionRepository.findPublicSessionDetailById(sessionId)
                .orElseThrow(SessionNotFoundException::new);

        ZonedDateTime nowColombo = ZonedDateTime.now(clock).withZoneSameInstant(COLOMBO_ZONE);
        if (!isPubliclyEligibleSession(session, nowColombo)) {
            throw new SessionNotFoundException();
        }

        Doctor doctor = session.getDoctor();
        Specialisation spec = doctor.getSpecialisation();
        boolean isPhysical = "PHYSICAL".equalsIgnoreCase(session.getSessionType());
        Room room = isPhysical ? session.getRoom() : null;
        OffsetDateTime bookingClosesAt = computeBookingClosesAt(session);
        int numbersRemaining = computeNumbersRemaining(session);
        boolean bookingOpen = isBookingOpen(session, nowColombo, bookingClosesAt, numbersRemaining);

        return new PublicSessionDetailResponse(
                session.getId(),
                doctor.getId(),
                doctor.getDisplayName(),
                doctor.getSlmcNumber(),
                spec.getId(),
                spec.getName(),
                doctor.getQualifications(),
                session.getSessionDate(),
                session.getStartTime(),
                session.getEndTime(),
                session.getSessionType().toUpperCase(Locale.ROOT),
                room != null ? room.getRoomNumber() : null,
                room != null ? room.getLocation() : null,
                session.getFee(),
                session.getStatus().toUpperCase(Locale.ROOT),
                session.getMaxPatients(),
                session.getMinutesPerPatient(),
                session.getDelayMinutes(),
                numbersRemaining,
                bookingOpen,
                bookingClosesAt);
    }

    private PublicSessionSummaryResponse toSessionSummary(
            Session session,
            ZonedDateTime nowColombo) {
        boolean isPhysical = "PHYSICAL".equalsIgnoreCase(session.getSessionType());
        Room room = isPhysical ? session.getRoom() : null;
        OffsetDateTime bookingClosesAt = computeBookingClosesAt(session);
        int numbersRemaining = computeNumbersRemaining(session);
        boolean bookingOpen = isBookingOpen(session, nowColombo, bookingClosesAt, numbersRemaining);

        return new PublicSessionSummaryResponse(
                session.getId(),
                session.getSessionDate(),
                session.getStartTime(),
                session.getEndTime(),
                session.getSessionType().toUpperCase(Locale.ROOT),
                room != null ? room.getRoomNumber() : null,
                room != null ? room.getLocation() : null,
                session.getFee(),
                session.getStatus().toUpperCase(Locale.ROOT),
                session.getMaxPatients(),
                session.getMinutesPerPatient(),
                session.getDelayMinutes(),
                numbersRemaining,
                bookingOpen,
                bookingClosesAt);
    }

    private static boolean isPubliclyEligibleSession(Session session, ZonedDateTime nowColombo) {
        Doctor doctor = session.getDoctor();
        if (doctor == null || !doctor.isActive()) {
            return false;
        }
        Specialisation specialisation = doctor.getSpecialisation();
        if (specialisation == null || !specialisation.isActive()) {
            return false;
        }
        String status = session.getStatus();
        if (status == null || !ELIGIBLE_STATUSES.contains(status.toUpperCase(Locale.ROOT))) {
            return false;
        }
        String type = session.getSessionType();
        if (type == null) {
            return false;
        }
        String normalizedType = type.toUpperCase(Locale.ROOT);
        if ("PHYSICAL".equals(normalizedType)) {
            if (session.getRoom() == null || !session.getRoom().isActive()) {
                return false;
            }
        } else if (!"ONLINE".equals(normalizedType)) {
            return false;
        }

        if (session.getMaxPatients() < 1 || session.getMaxPatients() > 60) {
            return false;
        }
        if (session.getMinutesPerPatient() < 5 || session.getMinutesPerPatient() > 30) {
            return false;
        }

        ZonedDateTime sessionEnd = ZonedDateTime.of(
                session.getSessionDate(), session.getEndTime(), COLOMBO_ZONE);
        return sessionEnd.isAfter(nowColombo);
    }

    private static List<Session> removeOverlappingSessions(List<Session> sessions) {
        if (sessions.size() <= 1) {
            return sessions;
        }
        List<Session> sorted = sessions.stream()
                .sorted(Comparator
                        .comparing(Session::getSessionDate)
                        .thenComparing(Session::getStartTime)
                        .thenComparing(Session::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        List<Session> accepted = new ArrayList<>();
        for (Session candidate : sorted) {
            boolean overlaps = accepted.stream().anyMatch(existing ->
                    existing.getSessionDate().equals(candidate.getSessionDate())
                            && candidate.getStartTime().isBefore(existing.getEndTime())
                            && existing.getStartTime().isBefore(candidate.getEndTime()));
            if (!overlaps) {
                accepted.add(candidate);
            }
        }
        return accepted;
    }

    private static OffsetDateTime computeBookingClosesAt(Session session) {
        ZonedDateTime sessionStart = ZonedDateTime.of(
                session.getSessionDate(), session.getStartTime(), COLOMBO_ZONE);
        int cutoffMinutes = "PHYSICAL".equalsIgnoreCase(session.getSessionType())
                ? PHYSICAL_CUTOFF_MINUTES
                : ONLINE_CUTOFF_MINUTES;
        return sessionStart.minusMinutes(cutoffMinutes).toOffsetDateTime();
    }

    private static int computeNumbersRemaining(Session session) {
        int allocated = Math.max(0, session.getNextAppointmentNumber() - 1);
        return Math.max(0, session.getMaxPatients() - allocated);
    }

    private static boolean isBookingOpen(
            Session session,
            ZonedDateTime nowColombo,
            OffsetDateTime bookingClosesAt,
            int numbersRemaining) {
        return ELIGIBLE_STATUSES.contains(session.getStatus().toUpperCase(Locale.ROOT))
                && numbersRemaining > 0
                && nowColombo.toOffsetDateTime().isBefore(bookingClosesAt);
    }

    private static boolean matchesName(Doctor doctor, String normalizedName) {
        if (normalizedName == null) {
            return true;
        }
        return doctor.getDisplayName() != null
                && doctor.getDisplayName().toLowerCase(Locale.ROOT)
                        .contains(normalizedName.toLowerCase(Locale.ROOT));
    }

    private static boolean matchesSpecialisation(
            Specialisation specialisation,
            String normalizedSpecialisation) {
        if (normalizedSpecialisation == null) {
            return true;
        }
        if (normalizedSpecialisation.matches("^[1-9]\\d{0,18}$")) {
            Long id = Long.parseLong(normalizedSpecialisation);
            return Objects.equals(specialisation.getId(), id);
        }
        return specialisation.getName() != null
                && specialisation.getName().equalsIgnoreCase(normalizedSpecialisation);
    }

    private static String normalizeOptionalText(String value, int maxLength, String fieldName) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new InvalidDiscoveryFilterException(
                    fieldName + " must be at most " + maxLength + " characters");
        }
        return trimmed;
    }

    private static LocalDate parseOptionalDate(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim(), STRICT_ISO_DATE);
        } catch (DateTimeParseException exception) {
            throw new InvalidDiscoveryFilterException("Date filter must use YYYY-MM-DD format");
        }
    }

    private static String normalizeOptionalSessionType(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        if (!"PHYSICAL".equals(normalized) && !"ONLINE".equals(normalized)) {
            throw new InvalidDiscoveryFilterException(
                    "Session type must be PHYSICAL or ONLINE");
        }
        return normalized;
    }

    private static Comparator<Doctor> resolveSortComparator(String sortParam) {
        String normalized = (sortParam == null || sortParam.isBlank())
                ? "name_asc"
                : sortParam.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "name_asc" -> Comparator.comparing(
                    Doctor::getDisplayName, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(Doctor::getId, Comparator.nullsLast(Comparator.naturalOrder()));
            case "name_desc" -> Comparator.comparing(
                    Doctor::getDisplayName, String.CASE_INSENSITIVE_ORDER).reversed()
                    .thenComparing(Doctor::getId, Comparator.nullsLast(Comparator.naturalOrder()));
            case "fee_asc" -> Comparator.comparing(Doctor::getConsultationFee)
                    .thenComparing(Doctor::getDisplayName, String.CASE_INSENSITIVE_ORDER);
            case "fee_desc" -> Comparator.comparing(Doctor::getConsultationFee).reversed()
                    .thenComparing(Doctor::getDisplayName, String.CASE_INSENSITIVE_ORDER);
            default -> throw new InvalidDiscoveryFilterException(
                    "Sort must be one of name_asc, name_desc, fee_asc, or fee_desc");
        };
    }

    private static PublicDoctorSearchResponse emptyPage(int page, int size) {
        return new PublicDoctorSearchResponse(List.of(), page, size, 0, 0, false, false);
    }

    public static final class InvalidDiscoveryFilterException extends RuntimeException {

        public InvalidDiscoveryFilterException(String message) {
            super(message);
        }
    }

    public static final class SessionNotFoundException extends RuntimeException {

        public SessionNotFoundException() {
            super("Session was not found");
        }
    }
}
