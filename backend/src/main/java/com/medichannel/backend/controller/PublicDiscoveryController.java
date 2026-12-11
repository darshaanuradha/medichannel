package com.medichannel.backend.controller;

import com.medichannel.backend.dto.PublicDoctorSearchResponse;
import com.medichannel.backend.dto.PublicNoticeResponse;
import com.medichannel.backend.dto.PublicSessionDetailResponse;
import com.medichannel.backend.dto.PublicSpecialisationResponse;
import com.medichannel.backend.realtime.PublicAvailabilityStreamService;
import com.medichannel.backend.service.PublicDiscoveryService;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/public")
public class PublicDiscoveryController {

    private final PublicDiscoveryService publicDiscoveryService;
    private final ObjectProvider<PublicAvailabilityStreamService> availabilityStreamProvider;

    public PublicDiscoveryController(PublicDiscoveryService publicDiscoveryService) {
        this(publicDiscoveryService, null);
    }

    @Autowired
    public PublicDiscoveryController(
            PublicDiscoveryService publicDiscoveryService,
            ObjectProvider<PublicAvailabilityStreamService> availabilityStreamProvider) {
        this.publicDiscoveryService = Objects.requireNonNull(publicDiscoveryService);
        this.availabilityStreamProvider = availabilityStreamProvider;
    }

    @GetMapping("/specialisations")
    public ResponseEntity<List<PublicSpecialisationResponse>> listSpecialisations() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic())
                .body(publicDiscoveryService.listActiveSpecialisations());
    }

    @GetMapping("/notices")
    public ResponseEntity<List<PublicNoticeResponse>> listNotices() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic())
                .body(publicDiscoveryService.listPublishedNotices());
    }

    @GetMapping("/doctors")
    public ResponseEntity<PublicDoctorSearchResponse> searchDoctors(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String specialisation,
            @RequestParam(required = false) String date,
            @RequestParam(required = false) String sessionType,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort) {
        PublicDoctorSearchResponse results = publicDiscoveryService.searchDoctors(
                name, specialisation, date, sessionType, page, size, sort);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(30)).cachePublic())
                .body(results);
    }

    @GetMapping("/sessions/{sessionId}")
    public ResponseEntity<PublicSessionDetailResponse> getSession(
            @PathVariable Long sessionId) {
        PublicSessionDetailResponse detail = publicDiscoveryService.getPublicSession(sessionId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(detail);
    }

    @GetMapping(value = "/availability/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> streamPublicAvailability() {
        PublicAvailabilityStreamService streamService = availabilityStreamProvider == null
                ? null
                : availabilityStreamProvider.getIfAvailable();
        SseEmitter emitter = streamService != null
                ? streamService.register()
                : new SseEmitter(0L);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(emitter);
    }

    @ExceptionHandler(PublicDiscoveryService.InvalidDiscoveryFilterException.class)
    ResponseEntity<Map<String, String>> handleInvalidFilter(
            PublicDiscoveryService.InvalidDiscoveryFilterException exception) {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<Map<String, String>> handleTypeMismatch() {
        return ResponseEntity.badRequest()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Invalid query or path parameter"));
    }

    @ExceptionHandler(PublicDiscoveryService.SessionNotFoundException.class)
    ResponseEntity<Map<String, String>> handleSessionNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Session was not found"));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<Map<String, String>> handleUnexpectedFailure() {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Unable to load doctor and session information"));
    }
}
