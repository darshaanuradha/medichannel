package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Room;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RoomRepository extends JpaRepository<Room, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select room from Room room where room.id = :roomId")
    Optional<Room> findByIdForUpdate(@Param("roomId") Long roomId);

    List<Room> findByActiveTrue();

    boolean existsByRoomNumberIgnoreCase(String roomNumber);

    boolean existsByRoomNumberIgnoreCaseAndIdNot(String roomNumber, Long id);

    @Query("""
            select room
            from Room room
            where (:activeFilter = false or room.active = :activeValue)
              and (:searchFilter = false
                   or lower(room.roomNumber) like :searchPattern escape '\\'
                   or lower(coalesce(room.location, '')) like :searchPattern escape '\\')
            order by lower(room.roomNumber) asc, room.id asc
            """)
    Page<Room> findFiltered(
            @Param("activeFilter") boolean activeFilter,
            @Param("activeValue") boolean activeValue,
            @Param("searchFilter") boolean searchFilter,
            @Param("searchPattern") String searchPattern,
            Pageable pageable);
}
