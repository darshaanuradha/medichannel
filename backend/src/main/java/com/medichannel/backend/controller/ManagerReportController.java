package com.medichannel.backend.controller;

import com.medichannel.backend.dto.ManagerDailyRevenueReportResponse;
import com.medichannel.backend.dto.ManagerDoctorLoadReportResponse;
import com.medichannel.backend.dto.ManagerOperationalSummaryReportResponse;
import com.medichannel.backend.service.ManagerReportService;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.util.Objects;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Manager endpoints for non-clinical operational reports (MN-04).
 */
@Validated
@RestController
@RequestMapping("/api/v1/manager/reports")
public class ManagerReportController {

    private final ManagerReportService reportService;

    public ManagerReportController(ManagerReportService reportService) {
        this.reportService = Objects.requireNonNull(reportService);
    }

    @GetMapping("/daily-revenue")
    public ResponseEntity<ManagerDailyRevenueReportResponse> getDailyRevenue(
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate fromDate,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate toDate) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(reportService.getDailyRevenue(fromDate, toDate));
    }

    @GetMapping("/doctor-load")
    public ResponseEntity<ManagerDoctorLoadReportResponse> getDoctorLoad(
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate fromDate,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate toDate,
            @RequestParam(required = false) @Positive Long doctorId) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(reportService.getDoctorLoad(fromDate, toDate, doctorId));
    }

    @GetMapping("/operational-summary")
    public ResponseEntity<ManagerOperationalSummaryReportResponse> getOperationalSummary(
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate fromDate,
            @RequestParam(required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate toDate) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(reportService.getOperationalSummary(fromDate, toDate));
    }
}
