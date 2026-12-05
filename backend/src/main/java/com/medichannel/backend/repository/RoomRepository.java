package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Room;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomRepository extends JpaRepository<Room, Long> {

    List<Room> findByActiveTrueOrderByRoomNumberAsc();
}
