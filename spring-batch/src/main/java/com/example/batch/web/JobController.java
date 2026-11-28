package com.example.batch.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.example.batch.batch.listener.RunRegistry;
import com.example.batch.config.FeedProperties;
import com.example.batch.service.JobTriggerService;
import com.example.batch.web.dto.LaunchResponse;
import com.example.batch.web.dto.LoadRequest;
import com.example.batch.web.dto.StatusResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST trigger API (mirrors the "-api" module of a typical batch service).
 *
 * <p><b>LEARN:</b> 202 Accepted + a status endpoint is the standard pattern for long-running work.
 * Controllers stay thin; they only validate input and delegate.
 */
@RestController
@RequestMapping("/api/jobs")
@RequiredArgsConstructor
public class JobController {

    private final JobTriggerService triggerService;
    private final RunRegistry registry;
    private final JobRepository jobRepository; // in Batch 6 the JobRepository also exposes read access (old JobExplorer)
    private final FeedProperties feedProperties;

    @PostMapping("/payment-load")
    public ResponseEntity<LaunchResponse> loadPayments(@Valid @RequestBody LoadRequest request) {
        Path inputFile = feedProperties.inbox().resolve(request.fileName()).toAbsolutePath().normalize();
        if (!Files.isRegularFile(inputFile)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Input file not found. Place it in the inbox: " + inputFile);
        }
        triggerService.launchPaymentLoad(request.fileName());
        return ResponseEntity.accepted().body(new LaunchResponse("paymentLoadJob", request.fileName(), "SUBMITTED"));
    }

    @PostMapping("/outbox")
    public ResponseEntity<LaunchResponse> publishOutbox() {
        triggerService.launchOutbox();
        return ResponseEntity.accepted().body(new LaunchResponse("outboxJob", "outbox", "SUBMITTED"));
    }

    /** {@code GET /api/jobs/status?key=payments-20261129.csv} (or key=outbox). */
    @GetMapping("/status")
    public ResponseEntity<StatusResponse> status(@RequestParam String key) {
        return registry.find(key)
                .map(jobRepository::getJobExecution)
                .map(this::toResponse)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private StatusResponse toResponse(JobExecution je) {
        List<StatusResponse.StepInfo> steps = je.getStepExecutions().stream()
                .map(s -> new StatusResponse.StepInfo(s.getStepName(), s.getStatus().name(),
                        s.getReadCount(), s.getFilterCount(), s.getWriteCount(), s.getSkipCount()))
                .toList();
        return new StatusResponse(je.getJobInstance().getJobName(), je.getId(),
                je.getStatus().name(), je.getExitStatus().getExitCode(), steps);
    }
}
