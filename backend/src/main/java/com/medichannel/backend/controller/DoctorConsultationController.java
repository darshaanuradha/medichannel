package com.medichannel.backend.controller;

import com.medichannel.backend.dto.ChatMessageRequest;
import com.medichannel.backend.dto.ChatMessageResponse;
import com.medichannel.backend.dto.ConsultationNoteRevisionResponse;
import com.medichannel.backend.dto.ConsultationNotesRequest;
import com.medichannel.backend.dto.ConsultationNotesResponse;
import com.medichannel.backend.service.DoctorConsultationService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Consultation notes and online chat for the signed-in doctor's own appointments. */
@RestController
@RequestMapping("/api/v1/doctor/sessions/{sessionId}/appointments/{appointmentId}")
public class DoctorConsultationController {

    private final DoctorConsultationService service;

    public DoctorConsultationController(DoctorConsultationService service) {
        this.service = service;
    }

    @GetMapping("/consultation")
    public ResponseEntity<ConsultationNotesResponse> notes(
            Authentication authentication,
            @PathVariable long sessionId,
            @PathVariable long appointmentId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.notes(userId(authentication), sessionId, appointmentId));
    }

    @PutMapping("/consultation")
    public ResponseEntity<ConsultationNotesResponse> saveNotes(
            Authentication authentication,
            @PathVariable long sessionId,
            @PathVariable long appointmentId,
            @Valid @RequestBody ConsultationNotesRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.saveNotes(userId(authentication), sessionId, appointmentId, request));
    }

    @GetMapping("/consultation/history")
    public ResponseEntity<List<ConsultationNoteRevisionResponse>> noteHistory(
            Authentication authentication,
            @PathVariable long sessionId,
            @PathVariable long appointmentId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.noteHistory(userId(authentication), sessionId, appointmentId));
    }

    @GetMapping("/messages")
    public ResponseEntity<List<ChatMessageResponse>> messages(
            Authentication authentication,
            @PathVariable long sessionId,
            @PathVariable long appointmentId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(service.chatHistory(userId(authentication), sessionId, appointmentId));
    }

    @PostMapping("/messages")
    public ResponseEntity<ChatMessageResponse> send(
            Authentication authentication,
            @PathVariable long sessionId,
            @PathVariable long appointmentId,
            @Valid @RequestBody ChatMessageRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(service.sendChatMessage(userId(authentication), sessionId, appointmentId, request.message()));
    }

    private static long userId(Authentication authentication) {
        return (Long) authentication.getPrincipal();
    }
}
