package com.training.tracking.web;

import com.training.tracking.dto.PlanExportRequest;
import com.training.tracking.security.UserPrincipal;
import com.training.tracking.service.PlanExportService;
import com.training.tracking.service.PlanPdfLayout;
import com.training.tracking.service.PlanPdfRenderer;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/plans")
public class PlanExportController {

    private final PlanExportService planExportService;
    private final PlanPdfLayout planPdfLayout;
    private final PlanPdfRenderer planPdfRenderer;

    public PlanExportController(PlanExportService planExportService,
                                PlanPdfLayout planPdfLayout,
                                PlanPdfRenderer planPdfRenderer) {
        this.planExportService = planExportService;
        this.planPdfLayout = planPdfLayout;
        this.planPdfRenderer = planPdfRenderer;
    }

    /**
     * The chosen plans as one PDF. Rendered after the read transaction has ended, so the slow part
     * holds no database connection. {@code 400} when a key isn't one of the caller's plans.
     */
    @PostMapping("/export")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal UserPrincipal principal,
                                         @Valid @RequestBody PlanExportRequest request) {
        LocalDate today = planExportService.today();
        PlanPdfLayout.Document document = planExportService.document(principal.id(), request, today);
        byte[] pdf = planPdfRenderer.render(planPdfLayout.xhtml(document));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header("Content-Disposition", ContentDisposition.attachment()
                        .filename("Trainingsplaene-" + today + ".pdf").build().toString())
                .cacheControl(CacheControl.noStore())
                .body(pdf);
    }
}
