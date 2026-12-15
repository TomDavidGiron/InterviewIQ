package com.cvoptimizer.cv_backend.service;

import com.cvoptimizer.cv_backend.interview.dto.JobDescriptionAnalysis;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class JobSkillExtractorService {

    /**
     * A skill we can recognise in a job posting: the words that signal it, and the question-bank
     * tags that test it. Skill names are for people ("Machine Learning"); tags are what the bank
     * uses ("ml"), so question selection must go through {@link #tagsFor}.
     */
    private record Skill(String name, List<String> variants, List<String> tags) {
    }

    private static final List<Skill> SKILLS = List.of(
            skill("Java", List.of("java"), "java", "jvm"),
            skill("Spring Boot", List.of("spring boot", "springboot", "spring framework", "spring mvc", "spring data"),
                    "spring boot", "spring"),
            skill("SQL", List.of("sql", "postgresql", "mysql", "relational database", "relational databases"), "sql"),
            skill("PostgreSQL", List.of("postgresql", "postgres"), "postgresql", "sql"),
            skill("NoSQL", List.of("nosql", "mongodb", "cassandra", "dynamodb"), "nosql", "mongodb"),
            skill("Docker", List.of("docker", "containers", "containerization"), "docker", "containers"),
            skill("Redis", List.of("redis", "cache", "caching"), "redis"),
            skill("REST", List.of("rest", "rest api", "rest apis", "restful", "api"), "rest", "api", "http"),
            skill("Terraform", List.of("terraform"), "devops", "cloud"),
            skill("IaC", List.of("infrastructure as code", "iac", "cloudformation", "aws cdk"), "devops", "cloud"),
            skill("Microservices", List.of("microservices", "distributed systems"), "microservices", "architecture"),
            skill("AWS", List.of("aws", "amazon web services", "ec2", "s3", "lambda"), "aws", "cloud"),
            skill("Azure / GCP", List.of("azure", "gcp", "google cloud"), "cloud", "azure", "gcp"),
            skill("Concurrency", List.of("concurrency", "multithreading", "thread safety", "parallelism"),
                    "concurrency", "async"),
            skill("System Design", List.of("system design", "scalability", "high availability"),
                    "system design", "architecture"),
            skill("Security", List.of("security", "authentication", "authorization", "oauth", "jwt"),
                    "security", "web-security", "owasp"),
            skill("Testing", List.of("unit testing", "integration testing", "junit", "testing", "mockito",
                    "testcontainers", "jest", "react testing library", "tdd"), "testing", "junit", "mockito", "tdd"),
            skill("Algorithms", List.of("algorithms", "data structures"), "algorithms", "data-structures"),
            skill("OOP / Design Patterns", List.of("object oriented", "object-oriented", "oop", "design patterns"),
                    "oop", "design patterns"),
            skill("Linux", List.of("linux", "bash", "shell scripting"), "linux", "bash", "os"),
            skill("React", List.of("react", "react.js", "reactjs", "next.js", "nextjs"), "react", "frontend"),
            skill("Frontend", List.of("frontend", "front end", "front-end", "html", "css", "accessibility", "wcag",
                    "responsive design", "web performance"), "frontend", "html", "css", "accessibility"),
            skill("JavaScript", List.of("javascript", "js", "typescript", "ts", "es6"), "javascript", "typescript"),
            skill("CI/CD", List.of("ci/cd", "ci cd", "pipeline", "github actions", "jenkins"), "ci/cd", "devops"),
            skill("Kubernetes", List.of("kubernetes", "k8s"), "kubernetes", "devops"),
            skill("Message Queues", List.of("kafka", "rabbitmq", "message queue", "message queues", "messaging"),
                    "kafka", "rabbitmq"),
            skill("Python", List.of("python"), "python"),
            skill("Django", List.of("django", "flask", "fastapi"), "django", "python"),
            skill("ETL", List.of("etl", "elt", "data pipeline", "data pipelines", "feature pipelines"), "etl"),
            skill("Airflow", List.of("airflow", "dag", "dags"), "airflow"),
            skill("dbt", List.of("dbt", "data build tool"), "dbt"),
            skill("Spark", List.of("spark", "pyspark", "hadoop", "databricks"), "etl", "data warehousing"),
            skill("Data Warehousing", List.of("snowflake", "bigquery", "redshift", "data warehouse"), "data warehousing"),
            skill("Data Analytics", List.of("pandas", "numpy", "tableau", "power bi", "data analysis",
                    "data analytics", "causal inference"), "data analytics", "statistics"),
            skill("Statistics", List.of("statistics", "statistical", "statistical analysis", "hypothesis testing",
                    "a/b test", "a/b tests", "a/b testing", "p-value", "probability"), "statistics"),
            skill("Machine Learning", List.of("machine learning", "ml", "ml models", "ml algorithms",
                    "scikit-learn", "sklearn", "xgboost", "lightgbm", "gradient boosting", "random forest",
                    "cross-validation", "cross validation", "overfitting", "regularization",
                    "feature engineering", "model training"), "ml"),
            skill("Deep Learning", List.of("deep learning", "pytorch", "tensorflow", "keras",
                    "neural network", "neural networks"), "deep learning", "ml"),
            skill("Recommender Systems", List.of("recommender", "recommender systems", "recommendation system",
                    "recommendation systems", "recommendation models", "recommendation engine",
                    "personalized recommendations", "collaborative filtering", "ranking models", "ndcg"),
                    "recommender systems", "ml"),
            skill("Computer Vision", List.of("computer vision", "image classification", "object detection", "opencv"),
                    "computer vision", "deep learning"),
            skill("NLP", List.of("nlp", "natural language processing", "embeddings", "text classification"), "nlp"),
            skill("Generative AI", List.of("generative ai", "genai", "gen ai", "llm", "llms",
                    "large language model", "large language models", "prompt engineering",
                    "retrieval augmented generation", "vector database", "vector databases",
                    "langchain", "agentic"), "nlp", "deep learning"),
            skill("MLOps", List.of("mlops", "model deployment", "model serving", "mlflow", "kubeflow", "sagemaker"),
                    "ml", "devops"),
            skill("Node.js", List.of("nodejs", "node.js", "node js"), "node", "javascript"),
            skill("Scala", List.of("scala"), "scala"),
            skill("Go", List.of("golang"), "go"),
            skill("Git", List.of("git", "version control"), "git"),
            skill("GitHub", List.of("github"), "github", "git"),
            skill("Scrum", List.of("scrum", "sprint planning", "daily standup", "sprint retrospective"), "scrum", "agile"),
            skill("Kanban", List.of("kanban"), "kanban", "agile"),
            // Bare "safe" is far too common a word to match directly (false-positive risk) —
            // only match the specific multi-word phrases that actually signal the framework.
            skill("SAFe", List.of("scaled agile framework", "scaled agile", "agile release train"), "safe", "agile"),
            skill("Jira", List.of("jira"), "jira", "agile")
    );

    private static final Map<String, Skill> SKILLS_BY_NAME = new HashMap<>();

    // Words that name a skill only in a job title: "ML Engineer - Recommendations" is about recommender
    // systems, but "make recommendations to stakeholders" in the body is not.
    private static final Map<String, List<String>> TITLE_ONLY_VARIANTS = Map.of(
            "Recommender Systems", List.of("recommendations", "recommendation", "personalization", "ranking"),
            "Computer Vision", List.of("vision", "imaging"),
            "NLP", List.of("language", "speech"),
            "Data Analytics", List.of("analytics", "insights")
    );

    static {
        for (Skill skill : SKILLS) {
            SKILLS_BY_NAME.put(skill.name().toLowerCase(Locale.ROOT), skill);
        }
    }

    // Section headings. "Nice to have" is checked first: "preferred qualifications" also contains "qualifications".
    private static final List<String> NICE_TO_HAVE_HINTS = List.of(
            "nice to have", "nice-to-have", "preferred", "bonus", "advantage", "a plus", "pluses", "יתרון"
    );
    private static final List<String> MUST_HAVE_HINTS = List.of(
            "must have", "must-have", "required", "requirements", "qualifications", "what we are looking for",
            "what we're looking for", "you have", "you will need", "about you", "who you are",
            "דרישות", "חובה", "נדרש"
    );

    // Role in the job title, most specific first: "Machine Learning Engineer" must not become a backend role.
    private static final List<Map.Entry<String, String>> TITLE_ROLES = List.of(
            Map.entry("machine learning", "machine learning engineer"),
            Map.entry("ml engineer", "machine learning engineer"),
            Map.entry("mlops", "machine learning engineer"),
            Map.entry("data scientist", "data scientist"),
            Map.entry("data science", "data scientist"),
            Map.entry("ai engineer", "ai engineer"),
            Map.entry("llm engineer", "ai engineer"),
            Map.entry("data engineer", "data engineer"),
            Map.entry("data analyst", "data analyst"),
            Map.entry("full stack", "fullstack engineer"),
            Map.entry("fullstack", "fullstack engineer"),
            Map.entry("frontend", "frontend engineer"),
            Map.entry("front end", "frontend engineer"),
            Map.entry("front-end", "frontend engineer"),
            Map.entry("backend", "backend engineer"),
            Map.entry("back end", "backend engineer"),
            Map.entry("back-end", "backend engineer"),
            Map.entry("devops", "devops engineer"),
            Map.entry("site reliability", "devops engineer"),
            Map.entry("platform", "platform engineer")
    );
    private static final Set<String> ML_ROLES = Set.of("machine learning engineer", "data scientist", "ai engineer");

    // Ranking weights: a skill in the title is what the job is about; the requirements list comes next.
    private static final int TITLE_WEIGHT = 100;
    private static final int REQUIRED_WEIGHT = 20;
    private static final int MENTION_WEIGHT = 3;
    private static final int MAX_COUNTED_MENTIONS = 5;
    private static final int MAX_MUST_HAVE = 8;
    private static final int MAX_TITLE_LENGTH = 120;

    private enum Section { GENERAL, REQUIRED, NICE_TO_HAVE }

    /** What was found about one skill while reading the posting. */
    private static final class Evidence {
        final Skill skill;
        final int order;
        boolean inTitle;
        boolean inRequired;
        boolean inNiceToHave;
        boolean inGeneral;
        int mentions;

        Evidence(Skill skill, int order) {
            this.skill = skill;
            this.order = order;
        }

        int score() {
            return (inTitle ? TITLE_WEIGHT : 0)
                    + (inRequired ? REQUIRED_WEIGHT : 0)
                    + Math.min(mentions, MAX_COUNTED_MENTIONS) * MENTION_WEIGHT;
        }

        /** Mentioned only under "nice to have": never ranked above a skill the job actually needs. */
        boolean onlyNiceToHave() {
            return inNiceToHave && !inTitle && !inRequired && !inGeneral;
        }
    }

    public Set<String> extractSkills(String text) {
        if (text == null || text.isBlank()) {
            return Collections.emptySet();
        }

        String normalized = normalize(text);
        Set<String> detected = new LinkedHashSet<>();
        for (Skill skill : SKILLS) {
            if (countMentions(normalized, skill) > 0) {
                detected.add(skill.name());
            }
        }
        return detected;
    }

    /** Every skill phrase found in the posting ("pandas", "cross-validation", ...), for ranking questions by text. */
    public Set<String> matchedTerms(String text) {
        Set<String> terms = new LinkedHashSet<>();
        if (text == null || text.isBlank()) {
            return terms;
        }
        String normalized = normalize(text);
        for (Skill skill : SKILLS) {
            for (String variant : skill.variants()) {
                if (phrasePattern(variant).matcher(normalized).find()) {
                    terms.add(variant);
                }
            }
        }
        return terms;
    }

    /**
     * Question-bank tags for the given skills, in the same priority order. A name that is not one of
     * our skills (for example a topic the user typed) is used as a tag as-is.
     */
    public Set<String> tagsFor(Collection<String> skills) {
        Set<String> tags = new LinkedHashSet<>();
        if (skills == null) {
            return tags;
        }
        for (String name : skills) {
            if (name == null || name.isBlank()) {
                continue;
            }
            Skill skill = SKILLS_BY_NAME.get(name.trim().toLowerCase(Locale.ROOT));
            if (skill != null) {
                tags.addAll(skill.tags());
            } else {
                tags.add(name.trim().toLowerCase(Locale.ROOT));
            }
        }
        return tags;
    }

    public JobDescriptionAnalysis analyzeJobDescription(String text) {
        JobDescriptionAnalysis analysis = new JobDescriptionAnalysis();

        if (text == null || text.isBlank()) {
            analysis.setNormalizedJobText("");
            analysis.setRoleHint("general software engineer");
            analysis.setSeniorityHint("mid");
            analysis.setDomainHint("general backend");
            analysis.setPlanningNotes(List.of("Empty job description received."));
            return analysis;
        }

        String normalized = normalize(text);
        analysis.setNormalizedJobText(normalized);

        String title = extractTitle(text);
        List<Evidence> ranked = rankSkills(text, title);
        boolean hasRequiredSection = ranked.stream().anyMatch(e -> e.inRequired);

        List<String> extracted = ranked.stream().map(e -> e.skill.name()).toList();

        List<String> mustHave = ranked.stream()
                .filter(e -> hasRequiredSection ? (e.inTitle || e.inRequired) : !e.onlyNiceToHave())
                .limit(hasRequiredSection ? MAX_MUST_HAVE : 5)
                .map(e -> e.skill.name())
                .toList();

        List<String> niceToHave = ranked.stream()
                .filter(e -> e.inNiceToHave)
                .map(e -> e.skill.name())
                .filter(name -> !mustHave.contains(name))
                .toList();

        analysis.setExtractedSkills(new ArrayList<>(extracted));
        analysis.setMustHaveSkills(new ArrayList<>(mustHave));
        analysis.setNiceToHaveSkills(new ArrayList<>(niceToHave));

        String roleHint = roleFromTitle(title).orElseGet(() -> extractRoleHint(normalized));
        analysis.setRoleHint(roleHint);
        analysis.setSeniorityHint(extractSeniorityHint(normalized));
        analysis.setDomainHint(ML_ROLES.contains(roleHint) ? "machine learning" : extractDomainHint(normalized));
        analysis.setPlanningNotes(buildPlanningNotes(analysis));

        return analysis;
    }

    public String extractRoleHint(String normalizedText) {
        if (normalizedText.contains("backend")) return "backend engineer";
        if (normalizedText.contains("full stack") || normalizedText.contains("fullstack")) return "fullstack engineer";
        if (normalizedText.contains("frontend") || normalizedText.contains("front end")) return "frontend engineer";
        if (normalizedText.contains("platform")) return "platform engineer";
        if (normalizedText.contains("devops")) return "devops engineer";
        if (normalizedText.contains("data engineer")) return "data engineer";
        if (normalizedText.contains("machine learning engineer") || normalizedText.contains("ml engineer")) {
            return "machine learning engineer";
        }
        if (normalizedText.contains("data scientist")) return "data scientist";
        if (normalizedText.contains("data analyst") || normalizedText.contains("data science")) return "data analyst";
        return "software engineer";
    }

    public String extractSeniorityHint(String normalizedText) {
        if (normalizedText.contains("senior") || normalizedText.contains("lead") || normalizedText.contains("staff")) {
            return "senior";
        }
        if (normalizedText.contains("junior") || normalizedText.contains("entry level") || normalizedText.contains("graduate")) {
            return "junior";
        }
        return "mid";
    }

    public String extractDomainHint(String normalizedText) {
        if (normalizedText.contains("distributed") || normalizedText.contains("scale") || normalizedText.contains("high throughput")) {
            return "distributed systems";
        }
        if (normalizedText.contains("cloud") || normalizedText.contains("aws") || normalizedText.contains("kubernetes")) {
            return "cloud infrastructure";
        }
        if (normalizedText.contains("payments") || normalizedText.contains("transactions")) {
            return "payments";
        }
        if (normalizedText.contains("data pipeline") || normalizedText.contains("etl")) {
            return "data systems";
        }
        return "general backend";
    }

    /**
     * Reads the posting line by line, tracking which section each line is in, and ranks every skill
     * found: title first, then the requirements list, then how often it is mentioned. Ties keep the
     * skill-list order so results are stable.
     */
    private List<Evidence> rankSkills(String text, String title) {
        Map<Skill, Evidence> found = new LinkedHashMap<>();
        String normalizedTitle = title == null ? "" : normalize(title);
        Section section = Section.GENERAL;

        for (String rawLine : text.split("\\R")) {
            String line = normalize(rawLine);
            if (line.isEmpty()) {
                continue;
            }
            Section heading = sectionHeading(line);
            if (heading != null) {
                section = heading;
            }
            boolean isTitle = !normalizedTitle.isEmpty() && line.equals(normalizedTitle);
            for (int i = 0; i < SKILLS.size(); i++) {
                Skill skill = SKILLS.get(i);
                int mentions = countMentions(line, skill);
                if (isTitle) {
                    for (String word : TITLE_ONLY_VARIANTS.getOrDefault(skill.name(), List.of())) {
                        if (phrasePattern(word).matcher(line).find()) {
                            mentions++;
                        }
                    }
                }
                if (mentions == 0) {
                    continue;
                }
                final int order = i;
                Evidence evidence = found.computeIfAbsent(skill, s -> new Evidence(s, order));
                evidence.mentions += mentions;
                if (isTitle) {
                    evidence.inTitle = true;
                } else {
                    switch (section) {
                        case REQUIRED -> evidence.inRequired = true;
                        case NICE_TO_HAVE -> evidence.inNiceToHave = true;
                        default -> evidence.inGeneral = true;
                    }
                }
            }
        }

        List<Evidence> ranked = new ArrayList<>(found.values());
        ranked.sort(Comparator
                .comparing(Evidence::onlyNiceToHave)
                .thenComparing(Comparator.comparingInt(Evidence::score).reversed())
                .thenComparingInt(e -> e.order));
        return ranked;
    }

    /** The section a heading line starts, or null when the line is content. Bullet points are never headings. */
    private Section sectionHeading(String line) {
        if (line.startsWith("-") || line.startsWith("*") || line.startsWith("•")) {
            return null;
        }
        int colon = line.indexOf(':');
        String head = colon >= 0 ? line.substring(0, colon) : line;
        // A heading is "Requirements:" or a short label line ("Nice to have"), not a sentence
        boolean looksLikeHeading = colon >= 0 ? head.length() <= 60 : head.length() <= 40 && !head.endsWith(".");
        if (!looksLikeHeading) {
            return null;
        }
        if (NICE_TO_HAVE_HINTS.stream().anyMatch(head::contains)) {
            return Section.NICE_TO_HAVE;
        }
        if (MUST_HAVE_HINTS.stream().anyMatch(head::contains)) {
            return Section.REQUIRED;
        }
        // Any other short "Something:" line (Responsibilities:, What you will do:) ends the previous section
        return colon >= 0 && colon == line.length() - 1 ? Section.GENERAL : null;
    }

    /** The first line, when it is short enough to be a job title. */
    private String extractTitle(String text) {
        for (String line : text.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                return trimmed.length() <= MAX_TITLE_LENGTH ? trimmed : null;
            }
        }
        return null;
    }

    private Optional<String> roleFromTitle(String title) {
        if (title == null) {
            return Optional.empty();
        }
        String normalizedTitle = normalize(title);
        return TITLE_ROLES.stream()
                .filter(entry -> normalizedTitle.contains(entry.getKey()))
                .map(Map.Entry::getValue)
                .findFirst();
    }

    private List<String> buildPlanningNotes(JobDescriptionAnalysis analysis) {
        List<String> notes = new ArrayList<>();
        notes.add("Role hint: " + analysis.getRoleHint());
        notes.add("Seniority hint: " + analysis.getSeniorityHint());
        notes.add("Domain hint: " + analysis.getDomainHint());

        if (!analysis.getMustHaveSkills().isEmpty()) {
            notes.add("Must-have skills detected: " + String.join(", ", analysis.getMustHaveSkills()));
        }

        if (!analysis.getNiceToHaveSkills().isEmpty()) {
            notes.add("Nice-to-have skills detected: " + String.join(", ", analysis.getNiceToHaveSkills()));
        }

        return notes;
    }

    private static Skill skill(String name, List<String> variants, String... tags) {
        return new Skill(name, variants, List.of(tags));
    }

    private String normalize(String text) {
        return text.toLowerCase(Locale.ROOT)
                .replace("\n", " ")
                .replace("\r", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    /** How many times any of the skill's variants appears as a whole phrase. */
    private int countMentions(String normalizedText, Skill skill) {
        int count = 0;
        for (String variant : skill.variants()) {
            Matcher matcher = phrasePattern(variant).matcher(normalizedText);
            while (matcher.find()) {
                count++;
            }
        }
        return count;
    }

    private static final Map<String, Pattern> PATTERN_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private Pattern phrasePattern(String phrase) {
        return PATTERN_CACHE.computeIfAbsent(phrase,
                p -> Pattern.compile("(?<![a-z0-9])" + Pattern.quote(p.toLowerCase(Locale.ROOT)) + "(?![a-z0-9])"));
    }
}
