package com.training.tracking.web;

import com.training.tracking.service.ImageUploadMetrics;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Map;

/**
 * A body over {@code spring.servlet.multipart.max-file-size} fails while the request is parsed,
 * before any controller is picked, so only advice for every controller sees it. Photos are the only
 * multipart upload the API takes.
 */
@RestControllerAdvice
public class UploadLimitHandler {

    private final ImageUploadMetrics uploadMetrics;

    public UploadLimitHandler(ImageUploadMetrics uploadMetrics) {
        this.uploadMetrics = uploadMetrics;
    }

    /**
     * Answers with a body of its own, like the rate limit's 429: {@code sendError} would dispatch to
     * {@code /error}, where Tomcat's cached parse failure raises this again and counts it twice.
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> uploadTooLarge() {
        uploadMetrics.record(ImageUploadMetrics.TOO_LARGE);
        return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).body(Map.of("error", "upload too large"));
    }
}
