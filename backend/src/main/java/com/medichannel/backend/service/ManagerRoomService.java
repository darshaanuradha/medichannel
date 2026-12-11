package com.medichannel.backend.service;

import com.medichannel.backend.config.CacheConfig;
import com.medichannel.backend.dto.ManagerRoomRequest;
import com.medichannel.backend.dto.ManagerRoomResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.entity.Room;
import com.medichannel.backend.exception.ResourceConflictException;
import com.medichannel.backend.exception.ResourceNotFoundException;
import com.medichannel.backend.repository.RoomRepository;
import java.util.Map;
import java.util.Objects;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages consultation rooms for MN-01 without deleting historical records (BR-11).
 */
@Service
public class ManagerRoomService {

    private static final String ROOM_NUMBER_CONSTRAINT = "rooms_room_number_key";
    private static final String DUPLICATE_ROOM_MESSAGE = "Room number already exists";
    private static final String DUPLICATE_ROOM_FIELD_MESSAGE =
            "A room with this number already exists";

    private final RoomRepository roomRepository;

    public ManagerRoomService(RoomRepository roomRepository) {
        this.roomRepository = Objects.requireNonNull(roomRepository);
    }

    @Transactional(readOnly = true)
    public PageResponse<ManagerRoomResponse> list(
            int page,
            int size,
            Boolean active,
            String search) {
        boolean hasSearch = ManagerQuerySupport.hasSearchText(search);
        String searchPattern = ManagerQuerySupport.toLikePattern(search);

        Page<Room> results = roomRepository.findFiltered(
                active != null,
                Boolean.TRUE.equals(active),
                hasSearch,
                searchPattern,
                PageRequest.of(page, size));
        return PageResponse.from(results.map(ManagerRoomService::toResponse));
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public ManagerRoomResponse create(ManagerRoomRequest request) {
        Objects.requireNonNull(request, "Room request must not be null");
        String roomNumber = request.roomNumber();
        if (roomRepository.existsByRoomNumberIgnoreCase(roomNumber)) {
            throw duplicateRoomNumberConflict();
        }

        Room room = new Room();
        room.setRoomNumber(roomNumber);
        room.setLocation(request.location());
        room.setActive(request.active() == null || request.active());

        return saveAndMap(room);
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public ManagerRoomResponse update(Long id, ManagerRoomRequest request) {
        Objects.requireNonNull(request, "Room request must not be null");
        Room room = findByIdOrThrow(id);
        String roomNumber = request.roomNumber();
        if (roomRepository.existsByRoomNumberIgnoreCaseAndIdNot(roomNumber, id)) {
            throw duplicateRoomNumberConflict();
        }

        room.setRoomNumber(roomNumber);
        room.setLocation(request.location());
        if (request.active() != null) {
            room.setActive(request.active());
        }

        return saveAndMap(room);
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_DOCTORS, allEntries = true)
    @Transactional
    public ManagerRoomResponse updateStatus(Long id, boolean active) {
        Room room = findByIdOrThrow(id);
        room.setActive(active);
        return toResponse(roomRepository.saveAndFlush(room));
    }

    private Room findByIdOrThrow(Long id) {
        return roomRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Room was not found"));
    }

    private ManagerRoomResponse saveAndMap(Room room) {
        try {
            return toResponse(roomRepository.saveAndFlush(room));
        } catch (DataIntegrityViolationException exception) {
            if (UniqueConstraintViolationClassifier.hasUniqueConstraintViolation(
                    exception, ROOM_NUMBER_CONSTRAINT)
                    || UniqueConstraintViolationClassifier.isUniqueViolation(exception)) {
                throw duplicateRoomNumberConflict();
            }
            throw exception;
        }
    }

    private static ResourceConflictException duplicateRoomNumberConflict() {
        return new ResourceConflictException(
                DUPLICATE_ROOM_MESSAGE,
                Map.of("roomNumber", DUPLICATE_ROOM_FIELD_MESSAGE));
    }

    private static ManagerRoomResponse toResponse(Room room) {
        return new ManagerRoomResponse(
                room.getId(),
                room.getRoomNumber(),
                room.getLocation(),
                room.isActive());
    }
}
