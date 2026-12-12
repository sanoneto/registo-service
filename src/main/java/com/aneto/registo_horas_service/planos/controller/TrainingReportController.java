package com.aneto.registo_horas_service.planos.controller;

import com.aneto.registo_horas_service.planos.dto.response.PlanoStatusResponse;
import com.aneto.registo_horas_service.planos.dto.response.TrainingPlanResponse;
import com.aneto.registo_horas_service.planos.service.MedicalReportExtractionService;
import com.aneto.registo_horas_service.planos.service.PdfService;
import com.aneto.registo_horas_service.planos.service.TrainingPlanService;
import com.aneto.registo_horas_service.planos.service.TrainingExecutionAuthorization;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/training")
public class TrainingReportController {

    private static final String X_USER_ID = "X-User-Id";

    private final TrainingPlanService trainingPlanService;
    private final MedicalReportExtractionService medicalReportExtractionServiceImpl;
    private final MedicalReportExtractionService reportReportVisbodyServiceImpl;
    private final PdfService pdfService;
    private final TrainingExecutionAuthorization accessPolicy;

    @GetMapping("/plan/{planId}/pdf")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<byte[]> downloadClinicalPdf(
            @PathVariable String planId,
            @RequestHeader(value = X_USER_ID, required = false) String username,
            org.springframework.security.core.Authentication authentication) {

        accessPolicy.requirePlanAccess(planId, authentication);
        TrainingPlanResponse plan = null;
        PlanoStatusResponse status = trainingPlanService.getStatusDoPlano(planId);

        if (status != null && status.getPlano() != null) {
            plan = status.getPlano();
        } else {
            plan = trainingPlanService.getOrGeneratePlan(null, accessPolicy.requireIdentity(authentication), planId);
        }

        if (plan == null) {
            return ResponseEntity.notFound().build();
        }

        byte[] pdfBytes = pdfService.generatePdfBytes(plan);

        String studentSlug = (plan.getUserProfile() != null && plan.getUserProfile().getStudentName() != null
                && !plan.getUserProfile().getStudentName().isBlank())
                ? plan.getUserProfile().getStudentName().trim().replaceAll("\\s+", "_")
                : planId;

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(
                ContentDisposition.attachment()
                        .filename("Plano_Treino_Clinico_" + studentSlug + ".pdf")
                        .build()
        );
        headers.setContentLength(pdfBytes.length);

        return ResponseEntity.ok()
                .headers(headers)
                .body(pdfBytes);
    }

    @PostMapping(value = "/visualbody-report", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> extractVisualBodyReport(
            @RequestPart("file") MultipartFile file) {
        try {
            String text = reportReportVisbodyServiceImpl.extractText(file);
            return ResponseEntity.ok(Map.of("visualBodyReportText", text));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("Erro ao extrair visual body: {}", e.getMessage());
            return ResponseEntity.status(500).body(Map.of("error", "Falha ao processar o ficheiro."));
        }
    }

    @PostMapping(value = "/medical-report", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<?> extractMedicalReport(
            @RequestPart("file") MultipartFile file) {
        try {
            String text = medicalReportExtractionServiceImpl.extractText(file);
            return ResponseEntity.ok(Map.of("medicalReportText", text));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("Erro ao extrair relatório médico: {}", e.getMessage());
            return ResponseEntity.status(500).body(Map.of("error", "Falha ao processar o ficheiro."));
        }
    }
}
