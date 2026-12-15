---
topic: testing
tags: testing, junit, mockito, tdd
---
# Software Testing

## The test pyramid
The test pyramid recommends many fast unit tests at the base, fewer integration tests in the middle, and only a few end-to-end tests at the top. Unit tests are cheap, run in milliseconds and point exactly to the failure; end-to-end tests give the most confidence that the whole system works but are slow, flaky and expensive to maintain. Inverting the pyramid (mostly UI tests, the "ice cream cone") leads to slow builds and tests nobody trusts.
A strong answer adapts the shape to the system: a service that mostly glues together a database and other APIs may need more integration tests than unit tests.

## Unit tests and integration tests
A unit test checks one small piece of logic, a class or function, in isolation, with its collaborators replaced when they are slow or external; it runs entirely in memory. An integration test checks that several parts work together with real infrastructure: the repository against a real database, the HTTP layer with serialization and validation, or a message consumer with a real broker. Unit tests find logic bugs quickly; integration tests find wiring, configuration, SQL and mapping bugs that unit tests with mocks cannot see.
Good unit tests are fast, independent of each other, repeatable and focused on behaviour rather than implementation details.

## Mocks, stubs, fakes and spies
Test doubles replace real dependencies. A stub returns canned answers to calls (the repository returns this user). A mock also verifies interactions: that a method was called with given arguments (the email service was asked to send one email). A fake is a simplified working implementation, such as an in-memory repository. A spy wraps a real object and records calls while keeping real behaviour. In Java, Mockito provides mock(), when(...).thenReturn(...), verify(...) and argument captors.
Over-mocking ties tests to implementation details, so refactoring breaks them even when behaviour is unchanged: mock at system boundaries (network, clock, external APIs), not every class.

## JUnit 5 essentials
JUnit 5 (Jupiter) marks tests with @Test and lifecycle methods with @BeforeEach, @AfterEach, @BeforeAll and @AfterAll. Assertions include assertEquals, assertTrue, assertThrows for expected exceptions, and assertAll to report several failures at once; AssertJ offers more readable fluent assertions. @ParameterizedTest with @ValueSource, @CsvSource or @MethodSource runs one test with many inputs; @Nested groups related tests; @DisplayName gives readable names; @Tag lets the build include or exclude groups such as slow tests. Extensions (@ExtendWith) integrate Mockito and Spring.
A strong answer follows the Arrange-Act-Assert structure and tests one behaviour per test.

## Testing Spring Boot applications
Spring Boot offers test slices that start only part of the context: @WebMvcTest for controllers with MockMvc (request mapping, validation, JSON and status codes), @DataJpaTest for repositories, and @JsonTest for serialization. @SpringBootTest starts the full application context for end-to-end tests inside the service, optionally on a random port. @MockitoBean (formerly @MockBean) replaces a bean with a Mockito mock. Each distinct context configuration is cached and reused between test classes, so too many variations slow the suite down.
Plain unit tests without Spring are still the fastest way to test business logic in services.

## Testcontainers
Testcontainers starts real dependencies, such as PostgreSQL, Kafka or Redis, in throwaway Docker containers during tests, so integration tests run against the same technology as production instead of an in-memory substitute such as H2, whose SQL dialect and behaviour differ. Containers can be shared across tests to save start-up time, and Spring Boot's @ServiceConnection wires the connection details automatically. The cost is that Docker must be available on developer machines and CI, and start-up adds seconds.
A strong answer explains which bugs H2 hides: database-specific SQL, JSON columns, extensions such as pgvector, and locking behaviour.

## Test-driven development
TDD works in short cycles: write a failing test for the next small piece of behaviour (red), write the simplest code that makes it pass (green), then improve the design while keeping the tests green (refactor). Benefits: every line of code is covered by a test from the start, the design becomes more modular because code must be testable, and the tests document the intended behaviour. Costs: slower at first, and harder when requirements are very unclear or for exploratory and UI-heavy work.
Interviewers often ask for an honest view: when TDD helps and when you would write tests after the code.

## Code coverage
Coverage measures which lines or branches the tests execute (JaCoCo for Java, coverage.py, Istanbul for JavaScript). Low coverage reliably shows untested code, but high coverage does not prove the tests are good: a test can execute code without asserting anything meaningful. Branch coverage is more informative than line coverage. Chasing 100% leads to tests of trivial getters and brittle tests; a pragmatic team sets a reasonable threshold and focuses on covering critical business logic and edge cases.
Mutation testing (PIT) measures test quality by changing the code slightly and checking that some test fails.

## Flaky tests
A flaky test sometimes passes and sometimes fails without any code change. Common causes: timing and asynchronous code tested with fixed sleeps, tests depending on execution order or shared state (a database row left by another test), the current time or time zone, random data, unordered collections compared as ordered, and real network calls. Fixes: wait for conditions instead of sleeping (Awaitility), isolate test data and clean up, inject a fixed clock, seed randomness, and replace external calls with fakes.
Flaky tests destroy trust in the build, so quarantine and fix them quickly rather than retrying until green.

## Contract testing
In a microservice system, end-to-end tests across all services are slow and brittle. Contract tests check the agreement between a consumer and a provider separately on each side: the consumer records the requests it makes and the responses it expects (a contract), and the provider's build verifies that it still satisfies every consumer contract. Tools include Pact and Spring Cloud Contract. Breaking API changes are then caught in the provider's pipeline before deployment.
A strong answer contrasts contract tests with schema validation (OpenAPI), which checks structure but not what each consumer actually relies on.

## End-to-end and UI tests
End-to-end tests drive the real application like a user, through the browser (Playwright, Cypress, Selenium) or through the public API, across all components. They catch integration problems nothing else does but are slow, need a full environment with test data, and break easily when the UI changes. Keep them few and focused on critical user journeys (sign up, checkout), use stable selectors such as data-testid or accessible roles rather than CSS paths, and wait for elements instead of sleeping.
For React components, React Testing Library tests behaviour the way a user sees it, by role and text, without a full browser.

## Load and performance testing
Performance tests check how a system behaves under expected and extreme traffic. Load tests apply the expected peak load and measure latency percentiles (p95, p99), throughput and error rate; stress tests push beyond it to find the breaking point; soak tests run for hours to reveal memory leaks and resource exhaustion; spike tests apply sudden bursts. Tools include JMeter, Gatling, k6 and Locust. Run them in a production-like environment, with realistic data volumes and traffic patterns, and monitor the servers and the database at the same time to find the bottleneck.
Report percentiles, not averages, because averages hide the slow requests users feel.

## Testing legacy code without tests
When changing untested legacy code, first add characterization tests that capture what the code currently does, right or wrong, so refactoring cannot change behaviour unnoticed. Find seams, places where a dependency can be replaced without editing the logic, for example by extracting an interface or passing the dependency in through the constructor. Make small, safe refactorings (extract method, introduce parameter) to make the code testable, then add proper tests for the behaviour you are about to change.
This approach comes from Michael Feathers' "Working Effectively with Legacy Code".

## What makes a good test
A good test checks one behaviour, has a descriptive name stating the scenario and the expected result, follows Arrange-Act-Assert, and fails with a clear message. It is deterministic, fast and independent of other tests and of execution order. It tests through the public interface rather than private methods, so refactoring does not break it, and covers edge cases: empty and null input, boundaries, errors and concurrency where relevant. Test code deserves the same care as production code, with shared setup in helpers or builders rather than copy-paste.
When a bug is found, first write a test that reproduces it, then fix it, so it cannot come back.
