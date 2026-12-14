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
    void sendsTheRecordingWithModelAndQuestionHintAndReturnsTheText() {
        server.expect(requestTo("https://api.openai.com/v1/audio/transcriptions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(content().multipartDataContains(java.util.Map.of(
                        "model", "gpt-4o-mini-transcribe",
                        "prompt", "What is a HashMap?")))
                // the file name tells OpenAI the format
                .andExpect(content().string(org.hamcrest.Matchers.containsString("filename=\"answer.webm\"")))
                .andRespond(withSuccess("{\"text\":\"  A HashMap stores key value pairs.  \"}", MediaType.APPLICATION_JSON));

        String text = service.transcribe(AUDIO, "audio/webm;codecs=opus", "What is a HashMap?");

        assertThat(text).isEqualTo("A HashMap stores key value pairs.");
        server.verify();
    }

    @Test
    void silenceThatEchoesTheQuestionIsTranscribedAgainWithoutTheHint() {
        String question = "What is the difference between PUT and PATCH? When would you use each?";
        // 1st call (with hint): the model returns the hint itself, as it does on silence
        server.expect(requestTo("https://api.openai.com/v1/audio/transcriptions"))
                .andExpect(content().multipartDataContains(java.util.Map.of("prompt", question)))
                .andRespond(withSuccess("{\"text\":\"" + question + "\"}", MediaType.APPLICATION_JSON));
        // 2nd call (no hint): silence comes back empty
        server.expect(requestTo("https://api.openai.com/v1/audio/transcriptions"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("name=\"prompt\""))))
                .andRespond(withSuccess("{\"text\":\"\"}", MediaType.APPLICATION_JSON));

        assertThat(service.transcribe(AUDIO, "audio/webm", question)).isEmpty();
        server.verify();
    }

    @Test
    void realAnswerIsKeptWhenItIsNotAnEcho() {
        server.expect(requestTo("https://api.openai.com/v1/audio/transcriptions"))
                .andRespond(withSuccess("{\"text\":\"PATCH updates part of a resource.\"}", MediaType.APPLICATION_JSON));

        assertThat(service.transcribe(AUDIO, "audio/webm", "What is PATCH?")).isEqualTo("PATCH updates part of a resource.");
        server.verify();
    }

    @Test
    void isEchoOf_detectsTheHintComingBack() {
        String question = "What is the difference between PUT and PATCH? When would you use each?";
        assertThat(TranscriptionService.isEchoOf("What is the difference between PUT and PATCH?", question)).isTrue();
        assertThat(TranscriptionService.isEchoOf("what is the difference between put and patch when would you use each", question)).isTrue();
        // a one-word answer that happens to appear in the question is retried without the hint, not dropped
        assertThat(TranscriptionService.isEchoOf("PATCH", question)).isTrue();
        assertThat(TranscriptionService.isEchoOf("PUT replaces the whole resource, PATCH changes part of it.", question)).isFalse();
        assertThat(TranscriptionService.isEchoOf("", question)).isFalse();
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
