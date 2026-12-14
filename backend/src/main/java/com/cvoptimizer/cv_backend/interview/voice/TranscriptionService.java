package com.cvoptimizer.cv_backend.interview.voice;

import com.cvoptimizer.cv_backend.interview.ai.config.AiEvaluationProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;

/**
 * Turns a recorded answer into text with OpenAI speech-to-text. The audio is only held in memory
 * for the request and sent to OpenAI; it is never written to disk or stored.
 */
@Service
public class TranscriptionService {

    public static final long MAX_AUDIO_BYTES = 10L * 1024 * 1024;
    // The question text is passed as a prompt so technical terms ("HashMap", "@Transactional") come out right
    private static final int MAX_PROMPT_CHARS = 800;

    // OpenAI infers the audio format from the file name, so map each recorder format to its extension
    private static final Map<String, String> EXTENSION_BY_MEDIA_TYPE = Map.of(
            "audio/webm", "webm",     // Chrome, Edge, Firefox
            "audio/ogg", "ogg",       // Firefox
            "audio/mp4", "mp4",       // Safari
            "audio/x-m4a", "m4a",
            "audio/m4a", "m4a",
            "audio/mpeg", "mp3",
            "audio/wav", "wav",
            "audio/x-wav", "wav",
            "video/webm", "webm"      // some browsers label audio-only WebM as video
    );

    private final AiEvaluationProperties aiProperties;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final String model;

    public TranscriptionService(AiEvaluationProperties aiProperties,
                                RestTemplate restTemplate,
                                ObjectMapper objectMapper,
                                @Value("${ai.transcription.model:gpt-4o-mini-transcribe}") String model) {
        this.aiProperties = aiProperties;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.model = model;
    }

    public boolean isAvailable() {
        return aiProperties.isConfigured();
    }

    /**
     * @param audio       the recording
     * @param contentType its media type as sent by the browser, e.g. "audio/webm;codecs=opus"
     * @param questionText the question being answered (optional), used as a spelling hint
     */
    public String transcribe(byte[] audio, String contentType, String questionText) {
        if (!isAvailable()) {
            throw new TranscriptionException(TranscriptionException.Reason.UNAVAILABLE, "Voice input is unavailable right now.");
        }
        if (audio == null || audio.length == 0) {
            throw new TranscriptionException(TranscriptionException.Reason.INVALID_AUDIO, "The recording is empty.");
        }
        if (audio.length > MAX_AUDIO_BYTES) {
            throw new TranscriptionException(TranscriptionException.Reason.INVALID_AUDIO, "The recording is too long (max 10 MB).");
        }
        String extension = extensionFor(contentType);
        if (extension == null) {
            throw new TranscriptionException(TranscriptionException.Reason.INVALID_AUDIO, "Unsupported audio format: " + contentType);
        }

        String prompt = prompt(questionText);
        String text = request(audio, extension, prompt);
        if (prompt != null && isEchoOf(text, prompt)) {
            // On silence or noise the model returns the hint itself. Ask again without it: silence then
            // comes back empty, and quiet but real speech still gets transcribed.
            text = request(audio, extension, null);
        }
        return text;
    }

    private String request(byte[] audio, String extension, String prompt) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(audio) {
            @Override
            public String getFilename() {
                return "answer." + extension;
            }
        });
        form.add("model", model);
        form.add("response_format", "json");
        if (prompt != null) {
            form.add("prompt", prompt);
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.setBearerAuth(aiProperties.getApiKey());

        try {
            String body = restTemplate.postForObject(
                    aiProperties.getBaseUrl() + "/audio/transcriptions",
                    new HttpEntity<>(form, headers),
                    String.class);
            JsonNode text = objectMapper.readTree(body).path("text");
            if (!text.isTextual()) {
                throw new IOException("Response has no text field");
            }
            return text.asText().trim();
        } catch (RestClientException | IOException e) {
            System.err.println("[TRANSCRIBE] OpenAI transcription failed: " + e.getMessage());
            throw new TranscriptionException(TranscriptionException.Reason.FAILED, "Could not transcribe the recording. Please try again.");
        }
    }

    /** True when the transcript is (part of) the hint rather than something the user said. */
    static boolean isEchoOf(String transcript, String prompt) {
        String said = normalize(transcript);
        return !said.isEmpty() && normalize(prompt).contains(said);
    }

    private static String normalize(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    static String extensionFor(String contentType) {
        if (contentType == null) {
            return null;
        }
        // "audio/webm;codecs=opus" -> "audio/webm"
        String mediaType = contentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
        return EXTENSION_BY_MEDIA_TYPE.get(mediaType);
    }

    private static String prompt(String questionText) {
        if (questionText == null || questionText.isBlank()) {
            return null;
        }
        String text = questionText.strip();
        return text.length() <= MAX_PROMPT_CHARS ? text : text.substring(0, MAX_PROMPT_CHARS);
    }
}
