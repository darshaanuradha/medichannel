package com.medichannel.backend.service;

import com.medichannel.backend.dto.ManagerNoticeRequest;
import com.medichannel.backend.dto.ManagerNoticeResponse;
import com.medichannel.backend.dto.PageResponse;
import com.medichannel.backend.entity.AuditLog;
import com.medichannel.backend.entity.Notice;
import com.medichannel.backend.exception.InvalidRequestException;
import com.medichannel.backend.exception.ResourceNotFoundException;
import com.medichannel.backend.repository.AuditLogRepository;
import com.medichannel.backend.repository.NoticeRepository;
import java.net.InetAddress;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import com.medichannel.backend.config.CacheConfig;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manager service for creating, updating, publishing, and deleting hospital notices (FR-018 / FR-14).
 */
@Service
public class ManagerNoticeService {

    private static final ZoneId COLOMBO = ZoneId.of("Asia/Colombo");
    private static final int MAX_PAGE_SIZE = 100;

    private final NoticeRepository noticeRepository;
    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    @Autowired
    public ManagerNoticeService(
            NoticeRepository noticeRepository,
            AuditLogRepository auditLogRepository) {
        this(noticeRepository, auditLogRepository, Clock.systemUTC());
    }

    ManagerNoticeService(
            NoticeRepository noticeRepository,
            AuditLogRepository auditLogRepository,
            Clock clock) {
        this.noticeRepository = Objects.requireNonNull(noticeRepository);
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(readOnly = true)
    public PageResponse<ManagerNoticeResponse> list(
            int page,
            int size,
            Boolean published,
            String search) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new InvalidRequestException("Invalid pagination parameters");
        }
        boolean hasSearch = ManagerQuerySupport.hasSearchText(search);
        String searchPattern = ManagerQuerySupport.toLikePattern(search);

        Page<Notice> results = noticeRepository.findManagerNotices(
                published != null,
                Boolean.TRUE.equals(published),
                hasSearch,
                searchPattern,
                PageRequest.of(page, size));
        return PageResponse.from(results.map(ManagerNoticeService::toResponse));
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_NOTICES, allEntries = true)
    @Transactional
    public ManagerNoticeResponse create(
            ManagerNoticeRequest request,
            Long actorUserId,
            String ipAddress) {
        Objects.requireNonNull(request, "Notice request must not be null");

        boolean shouldPublish = Boolean.TRUE.equals(request.published());
        Notice notice = new Notice();
        notice.setCreatedBy(actorUserId);
        notice.setTitle(request.title());
        notice.setContent(request.content());
        notice.setPublished(shouldPublish);
        notice.setPublishedAt(shouldPublish ? OffsetDateTime.now(clock.withZone(COLOMBO)) : null);

        Notice saved = noticeRepository.saveAndFlush(notice);
        recordAudit(actorUserId, "NOTICE_CREATED", saved.getId(), ipAddress);

        return toResponse(saved);
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_NOTICES, allEntries = true)
    @Transactional
    public ManagerNoticeResponse update(
            Long id,
            ManagerNoticeRequest request,
            Long actorUserId,
            String ipAddress) {
        Objects.requireNonNull(request, "Notice request must not be null");

        Notice notice = findByIdOrThrow(id);
        notice.setTitle(request.title());
        notice.setContent(request.content());
        if (request.published() != null) {
            boolean shouldPublish = request.published();
            if (shouldPublish && !notice.isPublished()) {
                notice.setPublishedAt(OffsetDateTime.now(clock.withZone(COLOMBO)));
            } else if (!shouldPublish) {
                notice.setPublishedAt(null);
            }
            notice.setPublished(shouldPublish);
        }

        Notice saved = noticeRepository.saveAndFlush(notice);
        recordAudit(actorUserId, "NOTICE_UPDATED", saved.getId(), ipAddress);

        return toResponse(saved);
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_NOTICES, allEntries = true)
    @Transactional
    public ManagerNoticeResponse updatePublishStatus(
            Long id,
            boolean published,
            Long actorUserId,
            String ipAddress) {
        Notice notice = findByIdOrThrow(id);
        notice.setPublished(published);
        notice.setPublishedAt(published ? OffsetDateTime.now(clock.withZone(COLOMBO)) : null);

        Notice saved = noticeRepository.saveAndFlush(notice);
        recordAudit(
                actorUserId,
                published ? "NOTICE_PUBLISHED" : "NOTICE_UNPUBLISHED",
                saved.getId(),
                ipAddress);

        return toResponse(saved);
    }

    @CacheEvict(cacheNames = CacheConfig.CACHE_PUBLIC_NOTICES, allEntries = true)
    @Transactional
    public void delete(
            Long id,
            Long actorUserId,
            String ipAddress) {
        Notice notice = findByIdOrThrow(id);
        noticeRepository.delete(notice);
        noticeRepository.flush();
        recordAudit(actorUserId, "NOTICE_DELETED", id, ipAddress);
    }

    private Notice findByIdOrThrow(Long id) {
        return noticeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notice was not found"));
    }

    private void recordAudit(
            Long actorUserId,
            String action,
            Long noticeId,
            String ipAddress) {
        AuditLog auditLog = new AuditLog();
        auditLog.setUserId(actorUserId);
        auditLog.setAction(action);
        auditLog.setEntityType("NOTICE");
        auditLog.setEntityId(noticeId);
        auditLog.setIpAddress(parseIpLiteral(ipAddress));
        auditLogRepository.saveAndFlush(auditLog);
    }

    private static InetAddress parseIpLiteral(String ipAddress) {
        if (ipAddress == null || ipAddress.isBlank()) {
            return null;
        }
        try {
            return InetAddress.ofLiteral(ipAddress.trim());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static ManagerNoticeResponse toResponse(Notice notice) {
        return new ManagerNoticeResponse(
                notice.getId(),
                notice.getCreatedBy(),
                notice.getTitle(),
                notice.getContent(),
                notice.isPublished(),
                notice.getPublishedAt(),
                notice.getCreatedAt());
    }
}
