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
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns a recorded answer into text with OpenAI speech-to-text. The audio is only held in memory
 * for the request and sent to OpenAI; it is never written to disk or stored.
 */
@Service
public class TranscriptionService {

    public static final long MAX_AUDIO_BYTES = 10L * 1024 * 1024;
    // Fast speech is about 3 words a second; anything far above that was not spoken in the recording
    static final double MAX_WORDS_PER_SECOND = 5.0;
    static final int WORD_ALLOWANCE = 10;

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
     * The question is deliberately not sent as a prompt: this model follows instructions, so on silence it
     * repeated the question or even answered it. Without a prompt, silence comes back empty.
     *
     * @param audio       the recording
     * @param contentType its media type as sent by the browser, e.g. "audio/webm;codecs=opus"
     * @param durationMs  how long the recording is, as measured by the browser (optional), used to spot
     *                    transcripts too long to have been spoken in it
     * @return the transcript, or "" when nothing was said
     */
    public String transcribe(byte[] audio, String contentType, Long durationMs) {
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

        String text = request(audio, extension);
        // Treated as empty, so the user is told nothing was caught instead of seeing words they never said
        if (isSilencePhrase(text) || !couldHaveBeenSpoken(text, durationMs)) {
            return "";
        }
        return text;
    }

    private String request(byte[] audio, String extension) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(audio) {
            @Override
            public String getFilename() {
                return "answer." + extension;
            }
        });
        form.add("model", model);
        form.add("response_format", "json");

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

    private static final Pattern LIST_LINE = Pattern.compile("(?m)^\\s*(?:\\d+\\.|[-*\u2022])\\s+\\S");

    /**
     * False for text that is written, not spoken: markdown (bold, headings, list lines) or more words than
     * the recording is long enough to hold. Such text means the model generated it instead of transcribing.
     */
    static boolean couldHaveBeenSpoken(String transcript, Long durationMs) {
        if (transcript == null || transcript.isBlank()) return true;
        if (transcript.contains("**") || transcript.contains("##")) return false;
        if (LIST_LINE.matcher(transcript).results().count() >= 2) return false;
        if (durationMs != null && durationMs > 0) {
            long words = transcript.trim().split("\\s+").length;
            double maxWords = durationMs / 1000.0 * MAX_WORDS_PER_SECOND + WORD_ALLOWANCE;
            return words <= maxWords;
        }
        return true;
    }

    /**
     * Whole transcripts the model makes up for silence or background noise. It learned them from video subtitles,
     * so they come back when nobody spoke. Only an exact match counts: an answer that merely contains
     * "thank you" is kept.
     */
    private static final Set<String> SILENCE_PHRASES = Set.of(
            "you", "thank you", "thanks", "thank you very much", "thank you so much",
            "thanks for watching", "thank you for watching", "thanks for watching bye",
            "thank you for watching bye", "please subscribe", "like and subscribe",
            "bye", "bye bye", "okay", "ok", "hmm", "um", "uh",
            "subtitles by the amara org community", "transcription by castingwords");

    static boolean isSilencePhrase(String transcript) {
        return SILENCE_PHRASES.contains(normalize(transcript));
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
}
