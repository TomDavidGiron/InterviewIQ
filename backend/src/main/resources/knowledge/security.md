---
topic: security
tags: security, web-security, owasp
---
# Application Security

## SQL injection
SQL injection happens when user input is concatenated into a SQL string, so crafted input such as ' OR '1'='1 changes the query's meaning: reading other users' data, bypassing login or deleting tables. The fix is parameterized queries (prepared statements), where the query structure is sent separately from the values, so input is always treated as data: PreparedStatement in JDBC, named parameters in JPA, and parameter binding in every ORM. Escaping by hand is error-prone. Defence in depth: give the application's database user the least privileges it needs and validate input types.
Watch for dynamic ORDER BY columns or table names, which cannot be parameters: check them against an allowlist.

## Cross-site scripting (XSS)
XSS lets an attacker run their JavaScript in other users' browsers, stealing session data, acting as the user or changing the page. Stored XSS saves the script in the database (a comment), reflected XSS bounces it from a URL parameter, and DOM-based XSS happens entirely in client code that writes untrusted data into the page. Defences: encode output for its context (HTML, attribute, JavaScript, URL); use frameworks that escape by default (React escapes text, but dangerouslySetInnerHTML and href="javascript:" bypass it); sanitize HTML that must be allowed with a library such as DOMPurify; add a Content Security Policy; and set session cookies HttpOnly so scripts cannot read them.
A strong answer names output encoding, not input filtering, as the primary fix.

## Cross-site request forgery (CSRF)
CSRF tricks a logged-in user's browser into sending a request the user did not intend, for example a hidden form on another site that posts to the bank's transfer endpoint; the browser attaches the session cookie automatically. Defences: anti-CSRF tokens (a random value in the form or a header that the attacker's page cannot read), SameSite cookies (Lax or Strict) so cookies are not sent on cross-site requests, checking the Origin header, and never changing state with GET requests. APIs authenticated only with a bearer token in the Authorization header are not exposed to CSRF, because browsers do not add that header automatically.
Spring Security enables CSRF protection by default for session-based apps.

## Password storage
Never store passwords in plain text or with a fast hash such as MD5 or SHA-256, because attackers can test billions of guesses per second against a leaked database. Use a slow, salted password-hashing function designed for this: bcrypt, scrypt or Argon2id. A unique random salt per password defeats precomputed rainbow tables and makes identical passwords hash differently; the work factor makes each guess expensive and can be raised as hardware gets faster. Encryption is the wrong tool, because it is reversible.
Also: rate-limit login attempts, check new passwords against lists of breached passwords, and support multi-factor authentication.

## Authentication versus authorization
Authentication verifies who the user is (password, one-time code, passkey, single sign-on); authorization decides what an authenticated user is allowed to do. Broken access control, where a user can reach data or actions that belong to someone else, is the top OWASP risk: for example changing an id in the URL (/orders/1234) to see another customer's order, known as IDOR. Every request must be checked on the server, both by role (is this user an admin?) and by ownership (does this order belong to this user?); hiding buttons in the UI is not protection.
Default to deny, and centralize the checks so new endpoints cannot forget them.

## JWT: structure and pitfalls
A JSON Web Token has three base64url parts: a header (algorithm), a payload of claims (subject, expiry, roles) and a signature. The server verifies the signature and trusts the claims without a database lookup, which makes JWTs convenient for stateless APIs. The payload is only encoded, not encrypted: never put secrets in it. Pitfalls: accepting the "none" algorithm or letting the token choose the algorithm, not validating expiry, issuer and audience, long-lived tokens that cannot be revoked before they expire, and storing them in localStorage where XSS can steal them.
Common pattern: short-lived access tokens plus refresh tokens that can be rotated and revoked.

## OAuth 2.0 and OpenID Connect
OAuth 2.0 is a delegation protocol: it lets an application get limited access to a user's resources on another service (scopes) without seeing the user's password, through an authorization server that issues access tokens. The authorization code flow with PKCE is the recommended flow for web, mobile and single-page apps; the client credentials flow is for service-to-service calls. OAuth is about authorization; OpenID Connect adds an identity layer on top, with an ID token that tells the app who logged in, which is what "Sign in with Google" uses.
A strong answer explains why the implicit flow is discouraged now: tokens in URLs leak.

## HTTPS and TLS
TLS encrypts traffic between client and server, protects it from tampering, and proves the server's identity through a certificate signed by a trusted certificate authority. During the handshake the two sides agree on keys using asymmetric cryptography, then switch to fast symmetric encryption for the data. Without HTTPS, anyone on the network path can read or change requests, including passwords and session cookies. HSTS tells browsers to always use HTTPS for a domain, preventing downgrade attacks.
Use TLS 1.2 or 1.3 only, renew certificates automatically, and terminate TLS at a load balancer or reverse proxy if needed.

## CORS
The browser's same-origin policy stops a page from reading responses from a different origin (scheme, host and port). Cross-Origin Resource Sharing lets a server opt in by sending Access-Control-Allow-Origin and related headers; for non-simple requests (custom headers, JSON bodies, PUT or DELETE) the browser first sends an OPTIONS preflight request. CORS is enforced by browsers only; it does not protect an API from curl, scripts or other servers, so it is not an authentication mechanism. Never combine a wildcard or reflected origin with Access-Control-Allow-Credentials: true.
List the exact frontend origins that may call the API.

## Secrets management
Secrets such as API keys, database passwords and signing keys must never be committed to source control, where they stay in the history even after deletion, or baked into container images and frontend code. Load them at runtime from environment variables or, better, a secrets manager (AWS Secrets Manager, HashiCorp Vault, the platform's secret store), with access limited to the services that need them. Rotate secrets regularly and immediately after a suspected leak, and use secret scanning in the repository and CI to catch accidental commits.
Logs and error messages must not print secrets either.

## Input validation and secure error handling
Validate all input on the server, whatever the client checked: types, lengths, ranges, formats and allowed values, preferably with an allowlist. Reject unexpected fields to avoid mass assignment, where a request sets properties such as isAdmin. Limit the size of uploads and request bodies, and check uploaded files' types by content, not only by extension. Error responses should be generic for clients (no stack traces, SQL errors or internal paths), while full details go to server logs with a correlation id.
Logging security events (failed logins, access denied) makes attacks visible.

## Rate limiting and brute-force protection
Rate limiting caps how many requests a client can make in a time window, protecting login endpoints from password guessing and credential stuffing, expensive endpoints from abuse, and the service from overload. Common algorithms are the token bucket (allows bursts up to the bucket size, then a steady rate), the fixed window and the sliding window. Limits can be per IP address, per user or per API key, and the server answers 429 Too Many Requests with a Retry-After header. In a cluster, counters must be shared (for example in Redis) or enforced at the gateway.
For logins, add progressive delays or CAPTCHA after repeated failures rather than permanently locking accounts.

## OWASP Top 10
The OWASP Top 10 lists the most critical web application security risks. The 2021 edition: broken access control, cryptographic failures, injection (SQL, command, and XSS), insecure design, security misconfiguration (default passwords, verbose errors, open cloud storage), vulnerable and outdated components, identification and authentication failures, software and data integrity failures (unsigned updates, insecure deserialization), security logging and monitoring failures, and server-side request forgery (SSRF).
A strong answer gives an example and a defence for each risk it mentions, rather than just reciting the list.

## Dependency and supply-chain security
Most application code comes from third-party libraries, and a vulnerable or malicious dependency compromises the whole application (Log4Shell is the classic example). Practices: keep dependencies up to date, scan them for known vulnerabilities in CI (OWASP Dependency-Check, Dependabot, npm audit), pin versions with lock files, remove unused packages, prefer well-maintained libraries, and verify package names to avoid typosquatting. Container base images need the same scanning and regular rebuilding.
A software bill of materials (SBOM) lists every component, so you can quickly tell whether a newly announced vulnerability affects you.
