package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Notice;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface NoticeRepository extends JpaRepository<Notice, Long> {

    @Query("""
            SELECT n
            FROM Notice n
            WHERE n.published = true
            ORDER BY COALESCE(n.publishedAt, n.createdAt) DESC, n.id DESC
            """)
    List<Notice> findAllPublishedOrderByLatest();
}
