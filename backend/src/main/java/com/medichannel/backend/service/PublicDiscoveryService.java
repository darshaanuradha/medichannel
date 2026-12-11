package com.medichannel.backend.service;

import com.medichannel.backend.dto.PublicDoctorDiscoveryItemResponse;
import com.medichannel.backend.dto.PublicDoctorSearchResponse;
import com.medichannel.backend.dto.PublicNoticeResponse;
import com.medichannel.backend.dto.PublicSessionDetailResponse;
import com.medichannel.backend.dto.PublicSessionSummaryResponse;
import com.medichannel.backend.dto.PublicSpecialisationResponse;
import com.medichannel.backend.entity.Doctor;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.entity.Session;
import com.medichannel.backend.entity.Specialisation;
import com.medichannel.backend.repository.AppointmentRepository;
import com.medichannel.backend.repository.DoctorRepository;
import com.medichannel.backend.repository.NoticeRepository;
import com.medichannel.backend.repository.RoomRepository;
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
import java.util.function.Function;
import java.util.stream.Collectors;
import com.medichannel.backend.config.CacheConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.Cacheable;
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
    private final RoomRepository roomRepository;
    private final AppointmentRepository appointmentRepository;
    private final NoticeRepository noticeRepository;
    private final Clock clock;

    @Autowired
    public PublicDiscoveryService(
            DoctorRepository doctorRepository,
            SessionRepository sessionRepository,
            SpecialisationRepository specialisationRepository,
            RoomRepository roomRepository,
            AppointmentRepository appointmentRepository,
            NoticeRepository noticeRepository) {
        this(
                doctorRepository,
                sessionRepository,
                specialisationRepository,
                roomRepository,
                appointmentRepository,
                noticeRepository,
                Clock.system(COLOMBO_ZONE));
    }

    public PublicDiscoveryService(
            DoctorRepository doctorRepository,
            SessionRepository sessionRepository,
            SpecialisationRepository specialisationRepository,
            RoomRepository roomRepository,
            AppointmentRepository appointmentRepository,
            NoticeRepository noticeRepository,
            Clock clock) {
        this.doctorRepository = Objects.requireNonNull(doctorRepository);
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.specialisationRepository = Objects.requireNonNull(specialisationRepository);
        this.roomRepository = Objects.requireNonNull(roomRepository);
        this.appointmentRepository = Objects.requireNonNull(appointmentRepository);
        this.noticeRepository = Objects.requireNonNull(noticeRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Cacheable(cacheNames = CacheConfig.CACHE_PUBLIC_SPECIALISATIONS)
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

    @Cacheable(cacheNames = CacheConfig.CACHE_PUBLIC_NOTICES)
    @Transactional(readOnly = true)
    public List<PublicNoticeResponse> listPublishedNotices() {
        return noticeRepository.findAllPublishedOrderByLatest()
                .stream()
                .map(notice -> new PublicNoticeResponse(
                        notice.getId(),
                        notice.getTitle(),
                        notice.getContent(),
                        notice.getPublishedAt() != null ? notice.getPublishedAt() : notice.getCreatedAt()))
                .toList();
    }

    @Cacheable(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS)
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

        Map<Long, Specialisation> activeSpecsById = specialisationRepository.findByActiveTrueOrderByNameAsc()
                .stream()
                .collect(Collectors.toMap(Specialisation::getId, Function.identity()));

        List<Doctor> activeDoctors = doctorRepository.findByActiveTrue()
                .stream()
                .filter(doctor -> activeSpecsById.containsKey(doctor.getSpecialisationId()))
                .filter(doctor -> matchesName(
                        doctor, activeSpecsById.get(doctor.getSpecialisationId()), normalizedName))
                .filter(doctor -> matchesSpecialisation(
                        activeSpecsById.get(doctor.getSpecialisationId()), normalizedSpecialisation))
                .sorted(sortComparator)
                .toList();

        if (activeDoctors.isEmpty()) {
            return emptyPage(page, size);
        }

        List<Long> doctorIds = activeDoctors.stream().map(Doctor::getId).toList();
        LocalDate queryFromDate = filterDate != null && filterDate.isAfter(todayColombo)
                ? filterDate
                : todayColombo;

        List<Session> rawSessions = sessionRepository
                .findByDoctorIdInAndSessionDateGreaterThanEqualAndStatusInOrderBySessionDateAscStartTimeAsc(
                        doctorIds, queryFromDate, ELIGIBLE_STATUSES);

        Map<Long, Room> activeRoomsById = roomRepository.findByActiveTrue()
                .stream()
                .collect(Collectors.toMap(Room::getId, Function.identity()));

        Map<Long, List<Session>> sessionsByDoctor = new HashMap<>();
        List<Long> eligibleSessionIds = new ArrayList<>();
        for (Session session : rawSessions) {
            if (!isPubliclyEligibleSession(session, nowColombo, activeRoomsById)) {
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
                    .computeIfAbsent(session.getDoctorId(), ignored -> new ArrayList<>())
                    .add(session);
            eligibleSessionIds.add(session.getId());
        }

        Map<Long, Integer> highestNumbersBySessionId = new HashMap<>();
        if (!eligibleSessionIds.isEmpty()) {
            for (AppointmentRepository.SessionHighestNumberProjection row :
                    appointmentRepository.findHighestAppointmentNumbersBySessionIds(eligibleSessionIds)) {
                highestNumbersBySessionId.put(
                        row.getSessionId(),
                        row.getHighestAppointmentNumber() != null ? row.getHighestAppointmentNumber() : 0);
            }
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
                    .map(session -> toSessionSummary(
                            session,
                            nowColombo,
                            activeRoomsById,
                            highestNumbersBySessionId.getOrDefault(session.getId(), 0)))
                    .toList();

            Specialisation spec = activeSpecsById.get(doctor.getSpecialisationId());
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

        Session session = sessionRepository.findById(sessionId)
                .orElseThrow(SessionNotFoundException::new);
        Doctor doctor = doctorRepository.findById(session.getDoctorId())
                .filter(Doctor::isActive)
                .orElseThrow(SessionNotFoundException::new);
        Specialisation spec = specialisationRepository.findById(doctor.getSpecialisationId())
                .filter(Specialisation::isActive)
                .orElseThrow(SessionNotFoundException::new);

        Room room = null;
        if ("PHYSICAL".equalsIgnoreCase(session.getSessionType())) {
            if (session.getRoomId() == null) {
                throw new SessionNotFoundException();
            }
            room = roomRepository.findById(session.getRoomId())
                    .filter(Room::isActive)
                    .orElseThrow(SessionNotFoundException::new);
        }

        ZonedDateTime nowColombo = ZonedDateTime.now(clock).withZoneSameInstant(COLOMBO_ZONE);
        if (!isPubliclyEligibleSessionTiming(session, nowColombo)) {
            throw new SessionNotFoundException();
        }

        OffsetDateTime bookingClosesAt = computeBookingClosesAt(session);
        int highestBooked = Objects.requireNonNullElse(
                appointmentRepository.findHighestAppointmentNumberForSession(session.getId()), 0);
        int numbersRemaining = Math.max(0, session.getMaxPatients() - highestBooked);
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
            ZonedDateTime nowColombo,
            Map<Long, Room> activeRoomsById,
            int highestBooked) {
        boolean isPhysical = "PHYSICAL".equalsIgnoreCase(session.getSessionType());
        Room room = isPhysical && session.getRoomId() != null
                ? activeRoomsById.get(session.getRoomId())
                : null;
        OffsetDateTime bookingClosesAt = computeBookingClosesAt(session);
        int numbersRemaining = Math.max(0, session.getMaxPatients() - highestBooked);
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

    private static boolean isPubliclyEligibleSession(
            Session session,
            ZonedDateTime nowColombo,
            Map<Long, Room> activeRoomsById) {
        String type = session.getSessionType();
        if (type == null) {
            return false;
        }
        String normalizedType = type.toUpperCase(Locale.ROOT);
        if ("PHYSICAL".equals(normalizedType)) {
            if (session.getRoomId() == null || !activeRoomsById.containsKey(session.getRoomId())) {
                return false;
            }
        } else if (!"ONLINE".equals(normalizedType)) {
            return false;
        }
        return isPubliclyEligibleSessionTiming(session, nowColombo);
    }

    private static boolean isPubliclyEligibleSessionTiming(
            Session session,
            ZonedDateTime nowColombo) {
        String status = session.getStatus();
        if (status == null || !ELIGIBLE_STATUSES.contains(status.toUpperCase(Locale.ROOT))) {
            return false;
        }
        if (session.getMaxPatients() == null || session.getMaxPatients() < 1 || session.getMaxPatients() > 60) {
            return false;
        }
        if (session.getMinutesPerPatient() == null || session.getMinutesPerPatient() < 5 || session.getMinutesPerPatient() > 30) {
            return false;
        }
        ZonedDateTime sessionEnd = ZonedDateTime.of(
                session.getSessionDate(), session.getEndTime(), COLOMBO_ZONE);
        return sessionEnd.isAfter(nowColombo);
    }

    private static List<Session> removeOverlappingSessions(List<Session> sessions) {
        List<Session> accepted = new ArrayList<>();
        for (Session candidate : sessions) {
            boolean overlaps = false;
            for (Session existing : accepted) {
                if (Objects.equals(existing.getSessionDate(), candidate.getSessionDate())
                        && candidate.getStartTime().isBefore(existing.getEndTime())
                        && existing.getStartTime().isBefore(candidate.getEndTime())) {
                    overlaps = true;
                    break;
                }
            }
            if (!overlaps) {
                accepted.add(candidate);
            }
        }
        return accepted;
    }

    private static OffsetDateTime computeBookingClosesAt(Session session) {
        int cutoffMinutes = "PHYSICAL".equalsIgnoreCase(session.getSessionType())
                ? PHYSICAL_CUTOFF_MINUTES
                : ONLINE_CUTOFF_MINUTES;
        return ZonedDateTime.of(session.getSessionDate(), session.getStartTime(), COLOMBO_ZONE)
                .minusMinutes(cutoffMinutes)
                .toOffsetDateTime();
    }

    private static boolean isBookingOpen(
            Session session,
            ZonedDateTime nowColombo,
            OffsetDateTime bookingClosesAt,
            int numbersRemaining) {
        String status = session.getStatus();
        boolean bookableStatus = "OPEN".equalsIgnoreCase(status)
                || "SCHEDULED".equalsIgnoreCase(status);
        return bookableStatus
                && numbersRemaining > 0
                && nowColombo.toOffsetDateTime().isBefore(bookingClosesAt);
    }

    private static boolean matchesName(
            Doctor doctor,
            Specialisation specialisation,
            String normalizedName) {
        if (normalizedName == null) {
            return true;
        }
        String queryLower = normalizedName.toLowerCase(Locale.ROOT);
        String displayName = doctor.getDisplayName() != null ? doctor.getDisplayName() : "";
        String slmc = doctor.getSlmcNumber() != null ? doctor.getSlmcNumber() : "";
        String qualifications = doctor.getQualifications() != null ? doctor.getQualifications() : "";
        String specName = specialisation != null && specialisation.getName() != null
                ? specialisation.getName()
                : "";

        String combinedRaw = (displayName + " " + slmc + " " + qualifications + " " + specName)
                .toLowerCase(Locale.ROOT);
        if (combinedRaw.contains(queryLower)) {
            return true;
        }

        String normalizedHaystack = normalizeSearchText(combinedRaw);
        String[] queryTokens = normalizeSearchText(queryLower).split(" ");
        boolean hasToken = false;
        for (String token : queryTokens) {
            if (token.isEmpty()) {
                continue;
            }
            hasToken = true;
            if (!normalizedHaystack.contains(token)) {
                return false;
            }
        }
        return hasToken;
    }

    private static String normalizeSearchText(String text) {
        return text.replaceAll("[^a-z0-9]+", " ").trim();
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
