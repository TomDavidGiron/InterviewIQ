package com.cvoptimizer.cv_backend.interview.voice;

import com.cvoptimizer.cv_backend.interview.ai.config.AiEvaluationProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class TranscriptionServiceTest {

    private static final byte[] AUDIO = {1, 2, 3, 4};

    private final AiEvaluationProperties properties = new AiEvaluationProperties();
    private final RestTemplate restTemplate = new RestTemplate();
    private MockRestServiceServer server;
    private TranscriptionService service;

    @BeforeEach
    void setUp() {
        properties.setEnabled(true);
        properties.setApiKey("test-key");
        server = MockRestServiceServer.bindTo(restTemplate).build();
        service = new TranscriptionService(properties, restTemplate, new ObjectMapper(), "gpt-4o-mini-transcribe");
    }

    @Test
    void sendsTheRecordingWithoutAnyPromptAndReturnsTheText() {
        server.expect(requestTo("https://api.openai.com/v1/audio/transcriptions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(content().multipartDataContains(java.util.Map.of("model", "gpt-4o-mini-transcribe")))
                // the question is never sent: the model answered it on silence
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("name=\"prompt\""))))
                // the file name tells OpenAI the format
                .andExpect(content().string(org.hamcrest.Matchers.containsString("filename=\"answer.webm\"")))
                .andRespond(withSuccess("{\"text\":\"  A HashMap stores key value pairs.  \"}", MediaType.APPLICATION_JSON));

        String text = service.transcribe(AUDIO, "audio/webm;codecs=opus", 4_000L);

        assertThat(text).isEqualTo("A HashMap stores key value pairs.");
        server.verify();
    }

    @Test
    void realAnswerIsKept() {
        server.expect(requestTo("https://api.openai.com/v1/audio/transcriptions"))
                .andRespond(withSuccess("{\"text\":\"PATCH updates part of a resource.\"}", MediaType.APPLICATION_JSON));

        assertThat(service.transcribe(AUDIO, "audio/webm", 3_000L)).isEqualTo("PATCH updates part of a resource.");
        server.verify();
    }

    @Test
    void madeUpSilencePhraseComesBackEmpty() {
        server.expect(requestTo("https://api.openai.com/v1/audio/transcriptions"))
                .andRespond(withSuccess("{\"text\":\"Thanks for watching!\"}", MediaType.APPLICATION_JSON));

        assertThat(service.transcribe(AUDIO, "audio/webm", 3_000L)).isEmpty();
        server.verify();
    }

    @Test
    void isSilencePhrase_onlyMatchesTheWholeTranscript() {
        assertThat(TranscriptionService.isSilencePhrase("Thank you.")).isTrue();
        assertThat(TranscriptionService.isSilencePhrase("  you ")).isTrue();
        assertThat(TranscriptionService.isSilencePhrase("Thank you for watching! Bye!")).isTrue();
        assertThat(TranscriptionService.isSilencePhrase("Subtitles by the Amara.org community")).isTrue();

        assertThat(TranscriptionService.isSilencePhrase("Thank you. An index speeds up lookups.")).isFalse();
        assertThat(TranscriptionService.isSilencePhrase("You use PATCH for partial updates.")).isFalse();
        assertThat(TranscriptionService.isSilencePhrase("")).isFalse();
    }

    @Test
    void generatedAnswerInsteadOfATranscriptComesBackEmpty() {
        // What a silent recording once returned in production: the model answered the question instead
        String essay = "Designing a Simple File Upload Service\n\n1. **Input Validation**:\n"
                + "    - **File Type Checking**: Ensure only allowed file types can be uploaded.\n"
                + "    - **File Size Limitation**: Set a maximum file size.";
        server.expect(requestTo("https://api.openai.com/v1/audio/transcriptions"))
                .andRespond(withSuccess("{\"text\":" + quote(essay) + "}", MediaType.APPLICATION_JSON));

        assertThat(service.transcribe(AUDIO, "audio/webm", 4_000L)).isEmpty();
        server.verify();
    }

    @Test
    void couldHaveBeenSpoken_rejectsWrittenTextAndTextTooLongForTheRecording() {
        String spoken = "I would check the file type and size, store it in S3 and scan it for viruses.";
        assertThat(TranscriptionService.couldHaveBeenSpoken(spoken, 6_000L)).isTrue();
        assertThat(TranscriptionService.couldHaveBeenSpoken(spoken, null)).isTrue();
        assertThat(TranscriptionService.couldHaveBeenSpoken("", 1_000L)).isTrue();
        // spoken numbers and dashes inside a sentence are fine
        assertThat(TranscriptionService.couldHaveBeenSpoken("First, validate. 2. Store it - safely.", 5_000L)).isTrue();

        assertThat(TranscriptionService.couldHaveBeenSpoken("Use **S3** for storage.", 5_000L)).isFalse();
        assertThat(TranscriptionService.couldHaveBeenSpoken("## Storage\nUse S3.", 5_000L)).isFalse();
        assertThat(TranscriptionService.couldHaveBeenSpoken("Steps:\n1. Validate\n2. Store", 5_000L)).isFalse();
        assertThat(TranscriptionService.couldHaveBeenSpoken("Steps:\n- validate\n- store", 5_000L)).isFalse();

        // 3 seconds hold at most 3 * 5 + 10 = 25 words
        String thirtyWords = "word ".repeat(30).trim();
        assertThat(TranscriptionService.couldHaveBeenSpoken(thirtyWords, 3_000L)).isFalse();
        assertThat(TranscriptionService.couldHaveBeenSpoken(thirtyWords, 10_000L)).isTrue();
    }

    private static String quote(String text) {
        try {
            return new ObjectMapper().writeValueAsString(text);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void openAiErrorBecomesAFriendlyFailure() {
        server.expect(requestTo("https://api.openai.com/v1/audio/transcriptions"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatThrownBy(() -> service.transcribe(AUDIO, "audio/ogg", null))
                .isInstanceOfSatisfying(TranscriptionException.class,
                        e -> assertThat(e.getReason()).isEqualTo(TranscriptionException.Reason.FAILED));
    }

    @Test
    void responseWithoutTextIsAFailure() {
        server.expect(requestTo("https://api.openai.com/v1/audio/transcriptions"))
                .andRespond(withSuccess("{\"error\":\"?\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> service.transcribe(AUDIO, "audio/mp4", null))
                .isInstanceOfSatisfying(TranscriptionException.class,
                        e -> assertThat(e.getReason()).isEqualTo(TranscriptionException.Reason.FAILED));
    }

    @Test
    void noApiKeyMeansUnavailableWithoutCallingOpenAi() {
        properties.setApiKey("");

        assertThatThrownBy(() -> service.transcribe(AUDIO, "audio/webm", null))
                .isInstanceOfSatisfying(TranscriptionException.class,
                        e -> assertThat(e.getReason()).isEqualTo(TranscriptionException.Reason.UNAVAILABLE));
        server.verify();
    }

    @Test
    void rejectsEmptyOversizedAndUnsupportedAudio() {
        assertInvalid(new byte[0], "audio/webm");
        assertInvalid(new byte[(int) TranscriptionService.MAX_AUDIO_BYTES + 1], "audio/webm");
        assertInvalid(AUDIO, "image/png");
        assertInvalid(AUDIO, null);
        server.verify();
    }

    @Test
    void mapsBrowserRecorderFormatsToFileExtensions() {
        assertThat(TranscriptionService.extensionFor("audio/webm;codecs=opus")).isEqualTo("webm");
        assertThat(TranscriptionService.extensionFor("audio/ogg; codecs=opus")).isEqualTo("ogg");
        assertThat(TranscriptionService.extensionFor("audio/mp4")).isEqualTo("mp4");
        assertThat(TranscriptionService.extensionFor("AUDIO/WAV")).isEqualTo("wav");
        assertThat(TranscriptionService.extensionFor("text/plain")).isNull();
    }

    private void assertInvalid(byte[] audio, String contentType) {
        assertThatThrownBy(() -> service.transcribe(audio, contentType, null))
                .isInstanceOfSatisfying(TranscriptionException.class,
                        e -> assertThat(e.getReason()).isEqualTo(TranscriptionException.Reason.INVALID_AUDIO));
    }
}
