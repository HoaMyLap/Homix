package com.example.smartmanager.ai;

import com.example.smartmanager.auth.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
@Slf4j
public class AiController {

    private final AiService aiService;
    private final AiReportService aiReportService;

    @GetMapping("/project/{projectId}/summary")
    @PreAuthorize("@securityService.hasProjectRole(#projectId, 'VIEWER')")
    public ResponseEntity<?> getProjectSummary(
            @PathVariable("projectId") String projectId,
            @RequestParam(name = "lang", defaultValue = "vi") String lang) {
        try {
            AiReportService.ReportStatusResponse cached = aiReportService.getReportStatus(projectId, lang);
            if ("COMPLETED".equals(cached.getStatus()) && !cached.isStale()
                    && cached.getSummary() != null && !cached.getSummary().isBlank()) {
                return ResponseEntity.ok(Map.of("summary", cached.getSummary()));
            }
            String summary = aiService.generateDailyProjectSummary(projectId, lang);
            return ResponseEntity.ok(Map.of("summary", summary));
        } catch (Exception e) {
            log.error("Lỗi khi sinh Báo cáo AI cho dự án {}: ", projectId, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Lỗi sinh báo cáo AI"));
        }
    }

    @GetMapping("/project/{projectId}/summary/status")
    @PreAuthorize("@securityService.hasProjectRole(#projectId, 'VIEWER')")
    public ResponseEntity<AiReportService.ReportStatusResponse> getProjectSummaryStatus(
            @PathVariable("projectId") String projectId,
            @RequestParam(name = "lang", defaultValue = "vi") String lang) {
        return ResponseEntity.ok(aiReportService.getReportStatus(projectId, lang));
    }

    @PostMapping("/project/{projectId}/summary/start")
    @PreAuthorize("@securityService.hasProjectRole(#projectId, 'VIEWER')")
    public ResponseEntity<AiReportService.ReportStatusResponse> startProjectSummary(
            @PathVariable("projectId") String projectId,
            @RequestParam(name = "lang", defaultValue = "vi") String lang,
            @RequestParam(name = "force", defaultValue = "false") boolean force,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        String userId = userPrincipal != null ? userPrincipal.getId() : null;
        AiReportService.ReportStatusResponse status = aiReportService.startReportGeneration(projectId, lang, userId, force);
        if ("RUNNING".equals(status.getStatus())) {
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(status);
        }
        return ResponseEntity.ok(status);
    }

    @PostMapping("/project/{projectId}/summary/viewing")
    @PreAuthorize("@securityService.hasProjectRole(#projectId, 'VIEWER')")
    public ResponseEntity<?> setViewingProjectSummary(
            @PathVariable("projectId") String projectId,
            @RequestParam(name = "viewing") boolean viewing,
            @AuthenticationPrincipal UserPrincipal userPrincipal) {
        if (userPrincipal != null) {
            aiReportService.setViewingReport(projectId, userPrincipal.getId(), viewing);
        }
        return ResponseEntity.ok(Map.of("success", true));
    }

    @PostMapping("/project/{projectId}/smart-search")
    @PreAuthorize("@securityService.hasProjectRole(#projectId, 'VIEWER')")
    public ResponseEntity<?> smartSearch(
            @PathVariable("projectId") String projectId,
            @RequestBody Map<String, String> body) {
        try {
            String query = body.get("query");
            String lang = body.getOrDefault("lang", "vi");
            if (query == null || query.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Từ khóa tìm kiếm không được để trống"));
            }
            java.util.List<AiSearchResultDto> results = aiService.smartSearchTasks(projectId, query, lang);
            return ResponseEntity.ok(results);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
