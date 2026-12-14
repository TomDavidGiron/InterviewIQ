package com.cvoptimizer.cv_backend.eval;

import com.cvoptimizer.cv_backend.TestcontainersConfiguration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Setup shared by the eval tests: the real application on Testcontainers Postgres (pgvector) with
 * real OpenAI calls. Excluded from the normal test run; run with ./mvnw test -Peval and
 * OPENAI_API_KEY set. Every eval class uses the same properties, so they share one Spring context.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Tag("eval")
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = {
        "ai.evaluation.enabled=true",
        "ai.evaluation.api-key=${OPENAI_API_KEY:}",
        // The eval calls the indexer itself, synchronously
        "rag.bootstrap-enabled=false"
})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public @interface EvalSpringTest {
}
