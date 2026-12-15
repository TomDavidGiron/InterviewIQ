---
topic: system design
tags: system design, microservices, architecture, kafka, rabbitmq, redis, docker, kubernetes, devops, ci/cd, cloud
---
# System Design, Microservices and DevOps

## Horizontal and vertical scaling
Vertical scaling (scaling up) moves to a bigger machine with more CPU and memory: simple, no code changes, but limited by the largest machine and a single point of failure. Horizontal scaling (scaling out) adds more machines behind a load balancer: nearly unlimited and more fault-tolerant, but the application must be stateless (sessions in a shared store or tokens, files in object storage), and data has to be replicated or partitioned. Databases are the hardest part to scale out: read replicas handle read-heavy load, and sharding splits data across nodes for write-heavy load.
A strong answer identifies the bottleneck first: CPU, memory, database connections, or I/O.

## Load balancing
A load balancer spreads requests across several instances and removes unhealthy ones using health checks. Algorithms include round robin, least connections, and hashing on the client or key (useful when requests should reach the same instance). Layer 4 balancers route by IP and port and are very fast; layer 7 balancers understand HTTP, so they can route by path or header, terminate TLS, and retry. Sticky sessions pin a user to one instance but hurt even distribution and failover, so stateless services are preferred.
The load balancer itself must be redundant, which managed cloud balancers provide.

## Caching strategies
Caching keeps frequently read data in fast storage (memory, Redis, a CDN) to cut latency and database load. Cache-aside (lazy loading): the application reads the cache, and on a miss loads from the database and stores the result. Write-through writes to the cache and the database together; write-behind writes to the cache and flushes to the database later, which is faster but can lose data. The hard part is invalidation: use time-to-live (TTL) values, delete or update cache entries when the data changes, and accept that cached data may be briefly stale. Eviction policies such as LRU decide what to drop when memory is full.
Watch for cache stampedes, when many requests miss the same hot key at once; use locking or early refresh.

## Redis
Redis is an in-memory key-value store with rich data structures: strings, hashes, lists, sets, sorted sets, streams and more, with operations that are atomic because commands run one at a time. Typical uses: caching, session storage, rate-limiting counters (INCR with EXPIRE), leaderboards with sorted sets, distributed locks, and lightweight queues or pub/sub. Data can be persisted to disk with snapshots (RDB) or an append-only file (AOF), and replication with Sentinel or Redis Cluster provides availability and sharding.
Because everything lives in memory, size the data, set TTLs and choose an eviction policy.

## Message queues and asynchronous processing
A message queue decouples producers from consumers: the producer sends a message and continues, and consumers process it at their own pace. This absorbs traffic spikes, lets slow work (emails, image processing, reports) run in the background, and isolates failures, because messages wait in the queue while a consumer is down. Delivery is usually at-least-once, so consumers must be idempotent and handle duplicates. Failed messages are retried with backoff and moved to a dead-letter queue after repeated failure.
RabbitMQ is a classic broker that routes messages to queues and deletes them once acknowledged; Kafka is a durable log that keeps messages for replay.

## Kafka
Kafka is a distributed, append-only log. Producers write records to topics, which are split into partitions; order is guaranteed only within a partition, so records with the same key (such as an order id) go to the same partition. Consumers in a consumer group divide the partitions between them and track their position with committed offsets, so several groups can read the same topic independently, and data can be replayed by resetting offsets. Records are kept for a retention period, not deleted on consumption. Replication across brokers provides durability.
Throughput scales with the number of partitions, which also caps how many consumers in one group can work in parallel.

## Microservices versus a monolith
A monolith is one deployable application: simple to develop, test, deploy and debug, with fast in-process calls and simple transactions. Microservices split the system into independently deployable services around business capabilities, each owning its data: teams can deploy and scale independently and use different technologies, at the cost of network calls, distributed data, eventual consistency, harder debugging and much more operational work (monitoring, tracing, deployment pipelines). Many teams start with a well-structured modular monolith and extract services only when team size or scaling needs justify it.
A strong answer names concrete reasons to split, not just "microservices scale better".

## Communication between microservices
Synchronous communication (REST or gRPC) is simple and gives an immediate answer, but couples services in time: if the callee is slow or down, the caller suffers, and long call chains multiply latency and failure. Asynchronous messaging through a broker decouples them and absorbs load, at the price of eventual consistency and harder tracing. Resilience patterns for synchronous calls: timeouts on every call, retries with exponential backoff and jitter for idempotent operations, circuit breakers that fail fast when a dependency keeps failing (Resilience4j), and bulkheads that isolate resources.
An API gateway gives clients one entry point and handles routing, authentication and rate limiting.

## Data consistency across services: sagas and the outbox
With one database per service there is no single ACID transaction across services, and two-phase commit scales poorly. A saga splits a business transaction into local transactions, one per service, each publishing an event that triggers the next; if a step fails, compensating actions undo the previous steps (refund the payment, release the stock). Sagas are coordinated by events (choreography) or by a central orchestrator. The transactional outbox pattern solves the dual-write problem: the service writes the event to an outbox table in the same local transaction as its data change, and a separate process publishes it to the broker.
Consumers must be idempotent, because events can be delivered more than once.

## CAP theorem and consistency models
The CAP theorem says that during a network partition a distributed data store must choose between consistency (every read sees the latest write, or gets an error) and availability (every request gets an answer, possibly stale). Since partitions cannot be ruled out, the real choice is CP or AP behaviour when they happen. Eventual consistency means replicas converge if writes stop, which is acceptable for likes or feeds but not for bank balances. PACELC adds that even without partitions there is a trade-off between latency and consistency.
A strong answer applies this to a concrete feature rather than labelling whole databases.

## Database replication and sharding
Replication copies data to several nodes. With leader-follower replication all writes go to the leader and reads can be served by followers; asynchronous replication is fast but followers lag, so a user may not see their own write (read-your-writes problems), while synchronous replication is safer but slower. Sharding (partitioning) splits the data across nodes by a key, such as user id, using hash or range partitioning, so each node holds and serves part of the data. The shard key decides everything: a bad key creates hot shards, and queries across shards or re-sharding are expensive.
Shard only when a single node with replicas and caching can no longer cope.

## Docker and containers
A container packages an application with its runtime, libraries and configuration so it runs the same everywhere; unlike a virtual machine it shares the host's kernel, so it starts in seconds and uses little overhead. An image is built from a Dockerfile in layers that are cached; ordering instructions from least to most frequently changed (dependencies before source code) speeds up builds. Multi-stage builds compile in one stage and copy only the result into a small runtime image. Best practices: small base images, run as a non-root user, one process per container, configuration through environment variables, and no secrets in the image.
Containers are ephemeral, so persistent data belongs in volumes or external services.

## Kubernetes basics
Kubernetes runs containers across a cluster and keeps the actual state matching the declared desired state. A Pod is the smallest unit, one or more containers sharing a network address. A Deployment manages replicated pods and rolling updates; a Service gives pods a stable address and load-balances between them; an Ingress routes external HTTP traffic; ConfigMaps and Secrets hold configuration. Liveness probes restart stuck containers, readiness probes keep traffic away from pods that are not ready, and resource requests and limits let the scheduler place pods. The Horizontal Pod Autoscaler adds pods based on CPU or custom metrics.
A strong answer explains what happens during a rolling update and how probes make it zero-downtime.

## CI/CD pipelines
Continuous integration means every change is merged often and verified automatically: build, unit and integration tests, static analysis and security scans run on each push or pull request, so problems are caught early while they are small. Continuous delivery keeps the main branch always releasable, producing a versioned artifact (such as a container image) that is promoted unchanged through environments; continuous deployment releases every passing change to production automatically. Safe releases use rolling, blue-green or canary deployments, feature flags to separate deploying from releasing, automated smoke tests and quick rollback.
Tools include GitHub Actions, GitLab CI and Jenkins; pipeline configuration lives in the repository.

## Observability: logs, metrics and traces
Observability lets you understand a running system from its outputs. Logs record discrete events; structured JSON logs with a correlation id can be searched and joined across services. Metrics are numeric time series (request rate, error rate, latency percentiles, CPU, queue length) that are cheap to store and drive dashboards and alerts; Prometheus and Grafana are common. Distributed tracing (OpenTelemetry, Jaeger) follows one request through all services, showing where time is spent. Alerts should fire on user-facing symptoms such as error rate and latency against service level objectives, not on every CPU spike.
The RED method (rate, errors, duration) is a good default set of metrics for each service.

## Designing a URL shortener
Requirements: create a short code for a long URL and redirect quickly, with far more reads than writes. Generate codes with base62 encoding of a unique id from a database sequence or a distributed id generator (short and collision-free), or a hash of the URL with collision checks. Store code to URL mappings in a key-value store or a database indexed by code. Serve redirects (301 if permanent and cacheable, 302 to count every click) through a cache such as Redis and a CDN, since popular links are read constantly. Record analytics asynchronously through a queue so redirects stay fast.
Discuss custom aliases, expiry, abuse prevention and how to scale reads with replicas and caching.
