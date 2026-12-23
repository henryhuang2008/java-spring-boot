# Stage 3 — Spring Security, JWT authentication, and user isolation

## Verification

The Maven Wrapper `verify` build passed after the Argon2id upgrade with one unit test and twelve PostgreSQL integration tests. All protected endpoint tests use tokens obtained through the actual registration and login endpoints. The authentication suite verifies normalized email uniqueness, password hashing, invalid passwords and input, rejection of missing, malformed, expired, tampered, wrong-issuer, wrong-audience, and missing-expiration tokens, and successful access with a valid token. It checks the captured application output and API responses for raw credentials, password hashes, and tokens. Two authenticated accounts with identically named categories are used to verify isolation across category and expense operations, budget writes, and summary queries.

Additional migration tests confirmed that new hashes contain the Argon2id algorithm identifier and configured costs, long Unicode passwords work without BCrypt truncation, incorrect passwords and overlength legacy passwords cannot change stored hashes, and both prefixed and unprefixed BCrypt accounts are upgraded after successful login. Repeated login using the current Argon2id parameters preserves the stored hash.

The tests generated signing secrets in memory and used PostgreSQL 17.12. The temporary Maven proxy settings and Testcontainers Ryuk workaround from earlier stages were used only for local verification. All test containers were removed afterward.

## 1. Authentication and authorization

Authentication determines who the caller is. Authorization determines what that caller can access. Both are required when Alice and Bob use the expense tracker.

Registration and login are public endpoints. Every other API endpoint requires a valid bearer token. The service resolves the user ID from Spring Security, then includes it in every owned-resource lookup and aggregate query.

| Concept | Question | Expense tracker example |
| --- | --- | --- |
| Authentication | Who is making this request? | Alice proves her password at login and later presents a valid JWT identifying her user ID. |
| Authorization | Is this user allowed to perform this action? | Alice can read and update her own expenses. The application rejects access to Bob's expenses. |

For example, Alice's request to `GET /api/expenses/42` can produce a different result depending on her credentials and the owner of expense 42.

| Request | Result |
| --- | --- |
| No token, expired token, or invalid token | `401 Unauthorized` |
| Valid Alice token and Alice owns expense 42 | `200 OK` |
| Valid Alice token and Bob owns expense 42 | `404 Not Found` under our ownership policy |
| Valid token but a separate role or permission rule denies the action | `403 Forbidden` in a role-based authorization scenario |

Spring Security checks authentication and endpoint authorization. The service and repository enforce ownership of individual resources. Our API returns `404` for resources owned by someone else so the caller cannot discover whether a particular ID exists.

## 2. User registration

The registration DTO validates the email, display name, and password. It normalizes the email by stripping surrounding whitespace and lowercasing with `Locale.ROOT`.

```mermaid
flowchart TD
    A["POST /api/auth/register"] --> B["RegisterRequest / validation"]
    B --> C["AuthController"]
    C --> D["AuthService register"]
    D --> E["Check email uniqueness"]
    E --> F["DelegatingPasswordEncoder / Argon2id"]
    F --> G["UserRepository saves user"]
    G --> H[("PostgreSQL")]
    D --> I["RegisterResponse"]
```

Argon2id is a salted password hashing function that requires computation and memory, making offline password guessing more expensive. The database stores the resulting hash. Login verifies the supplied password against this hash. The new password policy accepts 12 to 256 Java UTF-16 code units; existing BCrypt accounts retain their historical 72-byte UTF-8 verification limit until migration.

### Why Argon2id and how the migration works

Argon2id is the preferred password hashing algorithm in the [OWASP Password Storage Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html).

| Property | BCrypt (historical) | Argon2id (current) |
| --- | --- | --- |
| Cost parameter | Work factor | Memory, iterations and parallelism |
| Password verification limit | 72 UTF-8 bytes in our legacy verifier | Application-configured length limit |
| New stored hash format | `$2a$...` (or `{bcrypt}$2a$...`) | `{argon2id}$argon2id$v=19$...` |

Our `Argon2PasswordEncoder` uses a random 16-byte salt, a 32-byte hash, 19 MiB of memory, two iterations, and parallelism one. This is OWASP's minimum Argon2id configuration. Tune these costs against real deployment hardware and expected concurrent authentication traffic before exposing the service publicly. Bouncy Castle provides the Argon2 implementation used by Spring Security.

`DelegatingPasswordEncoder` selects a password encoder based on the prefix stored in the hash. It creates new hashes using Argon2id and verifies historical BCrypt hashes, including the unprefixed hashes from Stage 3. Unknown or unsupported hash formats fail authentication. We retain a 72-byte limit for BCrypt verification to avoid accepting a password by truncating a suffix.

Passwords cannot be recovered from their hashes to convert them in bulk. Spring Security can instead upgrade an older hash when the user supplies the correct password at login.

```mermaid
flowchart TD
    A["Login with email and password"] --> B["DelegatingPasswordEncoder selects hash algorithm"]
    B --> C{"Credential matches?"}
    C -->|No| D["401; stored hash stays unchanged"]
    C -->|Yes| E{"Hash needs an upgrade?"}
    E -->|Yes| F["Encode password with Argon2id"]
    F --> G["UserDetailsPasswordService replaces old hash"]
    G --> H["Issue JWT"]
    E -->|No| H
```

`DaoAuthenticationProvider` detects a successful password match and invokes our `PasswordHashUpgradeService` when the encoder reports that the hash needs an upgrade. The database update compares the previous hash before replacing it, so a concurrent credential change cannot be overwritten. The login transaction can write this upgrade. Accounts already using the current parameters keep their existing hash.

Our existing `users.password_hash VARCHAR(255)` column accommodates the new format. Migration happens in place at login while preserving the user ID and linked expenses, categories and budgets.

Read [SecurityConfig.java](../src/main/java/com/example/expensetracker/config/SecurityConfig.java), [LegacyBcryptPasswordEncoder.java](../src/main/java/com/example/expensetracker/security/LegacyBcryptPasswordEncoder.java), and [PasswordHashUpgradeService.java](../src/main/java/com/example/expensetracker/security/PasswordHashUpgradeService.java).

Concurrent registrations rely on the database's unique constraint as well as the service's existence check. A duplicate email produces `409 Conflict`.

Read [RegisterRequest.java](../src/main/java/com/example/expensetracker/dto/RegisterRequest.java) and [AuthService.java](../src/main/java/com/example/expensetracker/service/AuthService.java).

## 3. Login and JWT creation

```mermaid
sequenceDiagram
    participant C as Client
    participant A as AuthController
    participant S as AuthService
    participant M as AuthenticationManager
    participant U as UserDetailsService
    participant P as DelegatingPasswordEncoder
    participant J as AccessTokenService
    C->>A: Email and password
    A->>S: login(request)
    S->>M: authenticate(credentials)
    M->>U: Load user by email
    U-->>M: User details with password hash
    M->>P: Check password against hash
    P-->>M: Match
    M-->>S: Authenticated principal
    S->>J: issue(user ID)
    J-->>C: Signed access token via login response
```

The `AuthenticationManager` delegates username/password verification to a `DaoAuthenticationProvider` using our `UserDetailsService` and `PasswordEncoder`. Failed credentials produce `401 Unauthorized`. The access token is issued only after authentication succeeds.

JWTs are composed of three base64url-encoded parts, separated by dots.

```text
header.payload.signature
```

The header names the signing algorithm. The payload contains claims such as the user's subject ID, issuer, audience, issue time, and expiration. The signature uses HS256 with a shared secret. The payload is readable by the holder, so we put no passwords or sensitive user information inside it.

Read [AccessTokenService.java](../src/main/java/com/example/expensetracker/security/AccessTokenService.java) and [SecurityConfig.java](../src/main/java/com/example/expensetracker/config/SecurityConfig.java).

## 4. The Spring Security filter chain

On a protected API request the client sends an `Authorization: Bearer <token>` header. Spring Security's resource server support extracts and validates this token before the request can reach a controller.

```mermaid
flowchart TD
    A["HTTP request with bearer token"] --> B["SecurityFilterChain"]
    B --> C["BearerTokenAuthenticationFilter"]
    C --> D["JwtDecoder verifies token"]
    D --> E{"Valid token?"}
    E -->|"No"| F["401 Unauthorized"]
    E -->|"Yes"| G["SecurityContext holds JwtAuthenticationToken"]
    G --> H["Controller and Service"]
    H --> I["JwtCurrentUser resolves subject"]
    I --> J["Owner-scoped repository query"]
```

### How filters run before a controller

Spring Security is integrated into the servlet application through `DelegatingFilterProxy`, which delegates to `FilterChainProxy`. The latter selects a matching `SecurityFilterChain` and invokes its filters. These are the relevant responsibilities in our configuration.

| Component | Responsibility |
| --- | --- |
| `SecurityContextHolderFilter` | Establishes and clears the security context for the request. |
| `BearerTokenAuthenticationFilter` | Extracts the bearer token and asks the resource server authentication provider to authenticate it. |
| `JwtAuthenticationProvider` and `JwtDecoder` | Verify the JWT and produce an authenticated principal when validation succeeds. |
| `ExceptionTranslationFilter` | Converts downstream authentication and access-denied exceptions into HTTP security responses. |
| `AuthorizationFilter` | Checks whether the endpoint's access rules allow the request. |

When token validation succeeds, the bearer filter stores a `JwtAuthenticationToken` in the security context. The authorization filter then applies the configured route rules. Missing authentication on a protected route produces `401`; a bearer authentication failure can produce `401` directly through the authentication entry point. The Spring MVC controller is reached after the relevant security checks pass.

Our configuration in `SecurityConfig.java` creates the filter chain:

```java
http
    .sessionManagement(session ->
        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
    .authorizeHttpRequests(auth -> auth
        .requestMatchers(HttpMethod.POST,
            "/api/auth/register", "/api/auth/login").permitAll()
        .anyRequest().authenticated())
    .oauth2ResourceServer(resource -> resource.jwt(jwt -> {}));
```

The `oauth2ResourceServer(...).jwt(...)` configuration activates Spring Security's JWT bearer authentication. It uses the decoder we configured.

The configuration uses `SessionCreationPolicy.STATELESS`. Each request authenticates with its own token. Browser session login, HTTP Basic, and CSRF protection for cookie-based authentication are disabled because this API uses bearer headers.

## 5. JWT signature and expiry checks

### Signature verification

Our application creates a signed JWT using HS256, an HMAC with SHA-256 and a shared secret. The encoded header and payload form the signed input.

```text
encodedHeader.encodedPayload.encodedSignature
```

For HS256, the signature is calculated as follows (conceptually):

```text
signature = HMAC-SHA256(secret, encodedHeader + "." + encodedPayload)
```

When a token is received, the decoder verifies that its signature is valid for the supplied header and payload using the same secret. The decoder also explicitly requires the HS256 signing algorithm.

```mermaid
flowchart LR
    A["Header + payload"] --> B["HMAC-SHA256 using secret"]
    B --> C["Expected signature"]
    D["Presented signature"] --> E{"Signature matches?"}
    C --> E
    E -->|Yes| F["Proceed to claim validation"]
    E -->|No| G["401 Unauthorized"]
```

For example, suppose Alice's token contains the claim `"sub": "1"`. If someone modifies the payload to `"sub": "2"` and keeps the original signature, signature verification fails. Issuing a valid modified token would require the signing secret.

The JWT payload is readable data encoded with base64url. Signing establishes integrity and authenticity. It does not encrypt the payload. Keep the signing key confidential because anyone who obtains the shared key can create valid signatures. A stolen access token can also be used by its holder until expiration or signing-key rotation, so the application uses short-lived tokens.

### Expiry and claim validation

When login succeeds, `AccessTokenService.issue` records the current time and sets an expiration 15 minutes later.

```java
Instant now = Instant.now();

JwtClaimsSet claims = JwtClaimsSet.builder()
    .issuer(properties.issuer())
    .subject(userId.toString())
    .audience(List.of(properties.audience()))
    .issuedAt(now)
    .expiresAt(now.plus(properties.lifetime()))
    .build();
```

Think of an access token issued at 10:00 UTC with a 15-minute lifetime.

```mermaid
flowchart LR
    A["10:00 UTC — issued"] --> B["10:10 UTC — within lifetime"]
    B --> C["10:15 UTC — expires"]
    C --> D["10:16 UTC — rejected"]
```

A previously valid signature does not extend the token's lifetime. The JWT decoder validates the timestamp on each protected request.

| JWT claim | Purpose | Our configuration |
| --- | --- | --- |
| `sub` | Identifies the user | Required, positive numeric user ID |
| `iss` | Identifies the issuer | Must match `expense-tracker` |
| `aud` | Identifies the intended API | Must contain `expense-tracker-api` |
| `iat` | Records when the token was issued | Set on issuance |
| `exp` | Defines when the token expires | Required and checked |

The application combines `JwtTimestampValidator(Duration.ZERO)`, `JwtIssuerValidator`, and custom validation for required claims. A zero-duration clock skew means we configure no additional expiry tolerance. The timestamp validator also checks the not-before claim when present. The final principal comes from the validated subject, then `JwtCurrentUser` resolves the corresponding database account.

Read [SecurityConfig.java](../src/main/java/com/example/expensetracker/config/SecurityConfig.java) and [AccessTokenService.java](../src/main/java/com/example/expensetracker/security/AccessTokenService.java).

## 6. Ownership and authorization

```java
Optional<Expense> findByIdAndUserId(Long id, Long userId);
```

Even when the token is valid, an expense with a different owner produces `404 Not Found`. The service gets its identity from `JwtCurrentUser`, which reads the verified JWT subject from Spring Security's `SecurityContextHolder`. A user ID sent in a request body has no authority.

The resulting lookup is equivalent to this SQL:

```sql
SELECT *
FROM expenses
WHERE id = :expenseId AND user_id = :authenticatedUserId;
```

### Why aggregate queries must also be user scoped

An aggregate query calculates a value from multiple rows, such as the sum of all monthly expenses. That result can reveal private financial information even when the response contains no individual expense records.

Consider two users with categories having the same display name.

| User | Category | Spending | Budget |
| --- | --- | ---: | ---: |
| Alice | Food | $12.50 | $20.00 |
| Bob | Food | $100.00 | $200.00 |

For Alice, the correct summary is spending of $12.50, budget of $20.00, and remaining money of $7.50. An unscoped sum of both users' food expenses would produce $112.50. Returning that number would disclose information about Bob and produce an incorrect result for Alice.

The aggregate must include the owner constraint before grouping and summing. Our JPQL query does that:

```java
@Query("""
        select new com.example.expensetracker.dto.SpendingTotal(
            e.category.id, sum(e.amount))
        from Expense e
        where e.user.id = :userId
          and e.expenseDate >= :start and e.expenseDate < :end
        group by e.category.id
        """)
List<SpendingTotal> sumByCategory(
        @Param("userId") Long userId,
        @Param("start") LocalDate start,
        @Param("end") LocalDate end);
```

The equivalent SQL filters the rows by the authenticated user before calculating the totals.

```sql
SELECT category_id, SUM(amount)
FROM expenses
WHERE user_id = :authenticatedUserId
  AND expense_date >= :start
  AND expense_date < :end
GROUP BY category_id;
```

`BudgetService.summary` gets that user ID from `CurrentUser` and passes it into all three data queries:

1. Expense totals grouped by category for this user and month.
2. Monthly budget limits belonging to this user.
3. Categories belonging to this user.

This ensures all the data used to construct the report belongs to the authenticated user. The integration test uses two real accounts with identically named categories and verifies that each account gets its own correct spending and budget amounts. Filtering at the database boundary also means the application does not need to retrieve or aggregate another user's records in the first place.

Read [JwtCurrentUser.java](../src/main/java/com/example/expensetracker/security/JwtCurrentUser.java), [ExpenseRepository.java](../src/main/java/com/example/expensetracker/repository/ExpenseRepository.java), and [BudgetService.java](../src/main/java/com/example/expensetracker/service/BudgetService.java).

## Review exercises

- Register two users with the same normalized email and observe the conflict.
- Compare an unauthenticated request with a valid token and a valid token used to access another user's expense.
- Decode a JWT header and payload locally. Explain why changing the payload without the signing key invalidates the signature.
- Explain the difference between a password hash and a JWT signature.
- Explain why we need both the protected HTTP endpoints and owner-scoped repositories.
