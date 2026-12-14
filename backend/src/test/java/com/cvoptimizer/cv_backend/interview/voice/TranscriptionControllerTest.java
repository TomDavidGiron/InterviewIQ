package com.cvoptimizer.cv_backend.interview.voice;

import com.cvoptimizer.cv_backend.config.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TranscriptionControllerTest {

    private final TranscriptionService service = mock(TranscriptionService.class);
    private MockMvc mvc;

    private final MockMultipartFile recording =
            new MockMultipartFile("audio", "answer.webm", "audio/webm;codecs=opus", new byte[]{1, 2, 3});

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new TranscriptionController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void returnsTheTranscript() throws Exception {
        when(service.transcribe(any(), eq("audio/webm;codecs=opus"), eq("What is CORS?")))
                .thenReturn("CORS lets a server allow other origins.");

        mvc.perform(multipart("/api/interview/transcribe").file(recording).param("question", "What is CORS?"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("CORS lets a server allow other origins."));
    }

    @Test
    void invalidAudioIs400() throws Exception {
        when(service.transcribe(any(), any(), any()))
                .thenThrow(new TranscriptionException(TranscriptionException.Reason.INVALID_AUDIO, "The recording is empty."));

        mvc.perform(multipart("/api/interview/transcribe").file(recording))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("The recording is empty."));
    }

    @Test
    void noApiKeyIs503() throws Exception {
        when(service.transcribe(any(), any(), any()))
                .thenThrow(new TranscriptionException(TranscriptionException.Reason.UNAVAILABLE, "Voice input is unavailable right now."));

        mvc.perform(multipart("/api/interview/transcribe").file(recording))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void failedTranscriptionIs502() throws Exception {
        when(service.transcribe(any(), any(), any()))
                .thenThrow(new TranscriptionException(TranscriptionException.Reason.FAILED, "Could not transcribe the recording."));

        mvc.perform(multipart("/api/interview/transcribe").file(recording))
                .andExpect(status().isBadGateway());
    }

    @Test
    void missingFileIs400() throws Exception {
        mvc.perform(multipart("/api/interview/transcribe"))
                .andExpect(status().isBadRequest());
    }
}
