package com.medichannel.backend.repository;

import com.medichannel.backend.entity.Notice;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NoticeRepository extends JpaRepository<Notice, Long> {

    @Query("""
            SELECT n
            FROM Notice n
            WHERE n.published = true
            ORDER BY COALESCE(n.publishedAt, n.createdAt) DESC, n.id DESC
            """)
    List<Notice> findAllPublishedOrderByLatest();

    @Query("""
            select notice
            from Notice notice
            where (:publishedFilter = false or notice.published = :publishedValue)
              and (:searchFilter = false
                   or lower(notice.title) like :searchPattern escape '\\'
                   or lower(notice.content) like :searchPattern escape '\\')
            order by coalesce(notice.publishedAt, notice.createdAt) desc, notice.id desc
            """)
    Page<Notice> findManagerNotices(
            @Param("publishedFilter") boolean publishedFilter,
            @Param("publishedValue") boolean publishedValue,
            @Param("searchFilter") boolean searchFilter,
            @Param("searchPattern") String searchPattern,
            Pageable pageable);
}
