package com.cvoptimizer.cv_backend.interview.voice;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

@RestController
@RequestMapping("/api/interview/transcribe")
@Tag(name = "Interview", description = "Core interview flow — start, answer, summarise, history")
public class TranscriptionController {

    private final TranscriptionService transcriptionService;

    public TranscriptionController(TranscriptionService transcriptionService) {
        this.transcriptionService = transcriptionService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Transcribe a spoken answer",
            description = "Takes a recorded answer (webm, ogg, mp4, m4a, mp3 or wav, max 10 MB) and returns the text, "
                    + "or an empty text when nothing was said. The optional durationMs (the recording's length) lets the "
                    + "server discard text too long to have been spoken. The audio is not stored.")
    public ResponseEntity<Map<String, String>> transcribe(
            @RequestParam("audio") MultipartFile audio,
            @RequestParam(value = "durationMs", required = false) Long durationMs
    ) throws IOException {
        String text = transcriptionService.transcribe(audio.getBytes(), audio.getContentType(), durationMs);
        return ResponseEntity.ok(Map.of("text", text));
    }

    @ExceptionHandler(TranscriptionException.class)
    public ResponseEntity<Map<String, String>> handle(TranscriptionException e) {
        HttpStatus status = switch (e.getReason()) {
            case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
            case INVALID_AUDIO -> HttpStatus.BAD_REQUEST;
            case FAILED -> HttpStatus.BAD_GATEWAY;
        };
        return ResponseEntity.status(status).body(Map.of("error", e.getMessage()));
    }
}
