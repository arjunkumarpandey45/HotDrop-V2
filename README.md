# HotDrop V2

HotDrop V2 is a full-stack developer social platform where users can share project drops, discover other builders, follow profiles, and track project link health.

## Project Overview

This repository contains two applications:

- **`hotdrop-frontend`**: React + Vite client
- **`hotdrop-backend`**: Spring Boot API with PostgreSQL, Redis, WebSocket notifications, and scheduled link tracking

Core capabilities include:

- User signup/login/logout, email verification, and password reset via OTP
- JWT-based auth using secure cookies and refresh-token rotation
- Public feed with pagination, search, likes, comments, and sharing
- User profiles, follow/follower system, and user suggestions
- Real-time + polled notifications using STOMP/SockJS
- Developer analytics dashboard
- Project link verification + periodic uptime checks with notifications/email alerts
- Observability with Actuator + Prometheus (+ optional Grafana via Docker Compose)

## Tech Stack

### Frontend

- React 19
- Vite 8
- React Router
- Zustand
- Axios
- Tailwind CSS 4
- STOMP + SockJS for live notifications

### Backend

- Java 21
- Spring Boot 3.5
- Spring Security, Spring Data JPA, Spring WebSocket, Spring Mail
- PostgreSQL + Flyway migrations
- Redis (cache + token blacklist/rate limit support)
- Bucket4j (rate limiting)
- JWT (jjwt)
- Cloudinary (image uploads)
- Micrometer + Prometheus

## Repository Structure

```text
HotDrop-V2/
├── README.md
├── hotdrop-frontend/
│   ├── src/
│   ├── package.json
│   └── env.example
└── hotdrop-backend/
    ├── src/main/java/com/arjun/hotdrop_backend/
    ├── src/main/resources/application.yaml
    ├── src/main/resources/db/migration/
    ├── .env.example
    ├── docker-compose.yml
    └── monitoring/prometheus.yml
```

## Setup Instructions

### 1) Clone repository

```bash
git clone https://github.com/arjunkumarpandey45/HotDrop-V2.git
cd HotDrop-V2
```

### 2) Backend Setup (`hotdrop-backend`)

### Prerequisites

- Java 21
- PostgreSQL
- Redis

### Environment variables

Copy and fill backend env values:

```bash
cd hotdrop-backend
cp .env.example .env
```

Expected variables from `.env.example`:

- `POSTGRES_SQL_URI`
- `POSTGRES_SQL_USER`
- `POSTGRES_SQL_PASS`
- `REDIS_HOST`
- `REDIS_PORT`
- `REDIS_EXPIRY_TIME`
- `SECRET_KEY`
- `JWT_EXPIRY`
- `EMAIL_TOKEN_EXPIRY`
- `REFRESH_TOKEN_EXPIRATION`
- `FRONTEND_URL`
- `CLOUDINARY_CLOUD_NAME`
- `CLOUDINARY_API_KEY`
- `CLOUDINARY_API_SECRET`
- `ONE_IMAGE_SIZE`
- `TOTAL_IMAGE_SIZE`
- `SMTP_HOST`
- `SMTP_PORT`
- `SMTP_USER`
- `SMTP_PASS`
- `MAIL_USERNAME`
- `MAIL_PASSWORD`
- `BREVO_API_KEY`
- `GRAFANA_ADMIN_USER`
- `GRAFANA_ADMIN_PASSWORD`

### Run backend

```bash
./mvnw spring-boot:run
```

The backend runs on **`http://localhost:8080`** by default.

### Backend useful endpoints

- Health: `GET /actuator/health`
- Prometheus metrics: `GET /actuator/prometheus`
- Swagger UI: `GET /swagger-ui.html`

### 3) Frontend Setup (`hotdrop-frontend`)

### Prerequisites

- Node.js (LTS recommended)
- npm

### Environment variables

```bash
cd ../hotdrop-frontend
cp env.example .env
```

Set:

- `VITE_BACKEND_URL` (example: `http://localhost:8080`)
- `VITE_FRONTEND_URL`
- `VITE_EMAILJS_PUBLIC_KEY`
- `VITE_EMAILJS_SERVICE_ID`
- `VITE_EMAILJS_TEMPLATE_ID`

### Run frontend

```bash
npm install
npm run dev
```

Frontend default dev server is **`http://localhost:5173`**.

## Scripts

### Frontend scripts

From `hotdrop-frontend`:

- `npm run dev` – start dev server
- `npm run build` – create production build
- `npm run preview` – preview production build locally
- `npm run lint` – run ESLint

### Backend scripts

From `hotdrop-backend`:

- `./mvnw spring-boot:run` – run app
- `./mvnw test` – run tests
- `./mvnw clean package` – build JAR

## API Domain Overview

- **Auth**: `/auth/*` (signup, login, refresh, verify-email, resend-email, forgot-password, verify-otp, logout)
- **Posts**: `/posts/*` (feed, create, like, comment, share, link verification)
- **Users**: `/users/*` (search, profile, follow, followers/following, suggestions, me)
- **Notifications**: `/notifications/*` (list, unread count, mark read/all read)
- **Analytics**: `/api/v1/developer/dashboard/stats`

## Monitoring Stack (Optional)

`hotdrop-backend/docker-compose.yml` includes:

- Prometheus on `9090`
- Grafana on `3000`
- Redis on `6379`

Run from `hotdrop-backend`:

```bash
docker compose up -d
```

Prometheus scrapes backend metrics from `http://host.docker.internal:8080/actuator/prometheus`.

## Security Notes

- Stateless JWT auth using cookies + refresh token rotation
- Rate limiting on sensitive/public endpoints
- Blacklisting flow for email-verification tokens in Redis
- Auth-protected write operations for posts and profiles

## Recent Authentication & Session Security Hardening

- **True Stateless Multi-Device Sessions**
  - Removed global `isLoggedIn` coupling
  - Device-scoped refresh token persistence

- **Refresh Token Rotation**
  - Single-use refresh token rotation on `/auth/refresh`

- **JWT Purpose Claim Separation**
  - Distinct token-purpose claims for auth and email verification

- **Redis Token Blacklisting with TTL**
  - Dynamic TTL based on token remaining lifespan

- **Performance and Layer Decoupling**
  - Consolidated auth result flow and service-layer token handling

- **Defensive Cookie and Endpoint Scoping**
  - Hardened cookie attributes and endpoint access behavior

## SSRF Protection & Outbound HTTP Security Architecture

HotDrop V2 implements production-grade defense-in-depth against Server-Side Request Forgery (SSRF) for all user-submitted URLs.

### Threat Model
User-submitted URLs (project drop links, link verification, uptime polling, and automated tech detection) could be abused to:
- Access cloud provider instance metadata endpoints (e.g. AWS/OpenStack `169.254.169.254`, GCP `metadata.google.internal`).
- Probe or exploit internal infrastructure services (e.g. PostgreSQL `5432`, Redis `6379`, Actuator endpoints).
- Probe container runtime daemons and internal RFC 1918 / RFC 4193 private network hosts.
- Exploit DNS rebinding (TOCTOU) where a public IP is returned during validation but a private IP is used during socket connection.
- Cause resource exhaustion via infinite redirect loops, slow response streaming, or unbounded redirect response bodies.

### Outbound HTTP Workflows
1. **Project Link Verification** (`PostServiceImpl.verifyProjectLink`): Verifies that user-supplied project links are live via an initial HEAD request, falling back safely to GET if HEAD returns 405.
2. **Technology Stack Detection** (`TechStackDetectorServiceImpl.detectTechStack`): Safely fetches landing page HTML and optional 404 error page probe to detect frameworks, libraries, and hosting platforms.
3. **Post Creation** (`PostServiceImpl.createNewPost`): Pre-validates project URLs against scheme, hostname, port, and DNS rules before saving posts.
4. **Asynchronous Detection** (`PostAsyncServiceImpl.processTechStackAndStatusAsync`): Background worker thread pool executing asynchronous tech detection for newly created drops.
5. **Scheduled Link Health Monitoring** (`LinkTrackingScheduler.startLiveTracking`): Scheduled background task periodically pinging active project URLs to alert developers when projects go down or recover.

### URL Validation & IP Classification (`UrlSecurityValidator`, `IpAddressClassifier`)
- **Scheme Validation**: Strictly allows only `http` and `https`. Schemes such as `file`, `gopher`, `ftp`, `data`, `ldap` are rejected.
- **Embedded Credentials**: URLs containing user-info credentials (`http://user:pass@host`) or authority `@` characters are rejected.
- **Host & Syntax Rules**: Rejects control characters, whitespace, backslashes, alternate/noncanonical IP formats (hexadecimal, octal, single-integer), and single-label internal hosts.
- **Prohibited TLDs & Hostnames**: Rejects `.local`, `.internal`, `.lan`, `.corp`, `.intranet`, `.onion`, `.arpa`, `.test`, `.example`, `.invalid`, `localhost`, `metadata.google.internal`, `instance-data`.
- **Authoritative IP Classification**:
  - **IPv4**: Loopback (`127.0.0.0/8`), Current network (`0.0.0.0/8`), Private networks (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`), Link-local / Cloud metadata (`169.254.0.0/16`), Carrier-grade NAT (`100.64.0.0/10`), Documentation (`192.0.2.0/24`, `198.51.100.0/24`, `203.0.113.0/24`), Benchmarking (`198.18.0.0/15`), Multicast (`224.0.0.0/4`), Reserved (`240.0.0.0/4`), Broadcast (`255.255.255.255`).
  - **IPv6**: Unspecified (`::`), Loopback (`::1`), Unique Local Address ULA (`fc00::/7`), Link-local (`fe80::/10`), Multicast (`ff00::/8`), Site-local (`fec0::/10`), Discard (`100::/64`), Documentation (`2001:db8::/32`), Benchmarking (`2001:2::/48`), Teredo tunneling (`2001:0000::/32`), ORCHIDv2 (`2001:20::/28`), NAT64 (`64:ff9b::/96`, `64:ff9b:1::/48`), 6to4 (`2002::/16`), IPv4-mapped (`::ffff:0:0/96`), and IPv4-compatible (`::/96`).

### Connection-Layer DNS Enforcement & IP Pinning (`SafeDnsHttpClient`, `HardenedHttpClientConnectionOperator`)
- **DNS Rebinding Defense**: Standard Java `HttpClient` does not allow pinning resolved IP addresses. HotDrop V2 utilizes `SafeDnsHttpClient` backed by Apache HttpComponents 5 and a custom `HardenedHttpClientConnectionOperator`.
- **IP Pinning**: `ConnectionPinningContext` pins the validated `InetAddress`es in a thread-local scope during request execution.
- **Pre-Socket Validation**: Right before opening the TCP socket, `HardenedHttpClientConnectionOperator.connect(...)` checks:
  1. That the target IP is not prohibited by `IpAddressClassifier`.
  2. That the target IP strictly matches the pre-validated pinned address. If DNS rebinding occurs between validation and connection, the socket connection is blocked before any packets are sent.
- **TLS SNI, Certificate, & Hostname Verification**: Outbound HTTPS requests connect to the validated IP while passing the original hostname to TLS SNI, verifying certificates against JVM trusted CAs, and running standard hostname verification via `DefaultHostnameVerifier`. Insecure TLS configurations are strictly forbidden.

### Redirect & Resource Boundaries (`SafeOutboundHttpServiceImpl`)
- **Manual Redirect Verification**: Automatic client redirects are disabled (`Redirect.NEVER`). Every 301, 302, 303, 307, 308 response is inspected manually:
  - Relative and absolute redirect locations are resolved and validated through `UrlSecurityValidator`.
  - Redirect loops are detected and aborted.
  - Maximum redirect hops are capped (`app.ssrf.max-redirects`, default 5).
- **Streaming Byte Limits**: HTML response bodies are streamed and capped (`app.ssrf.max-html-body-bytes`, default 2 MB; probe default 100 KB). Reading terminates immediately upon reaching the limit, preventing memory exhaustion.
- **Bounded Redirect Draining**: Never uses unbounded `transferTo()`. Redirect response bodies are drained up to a bounded maximum (`app.ssrf.max-drain-bytes`, default 8 KB) before closing the stream.
- **Bounded Total Deadline**: Enforces an overall operation deadline (`app.ssrf.overall-deadline`, default 15s; probe default 2.5s) covering all redirects and retries, rather than granting a fresh timeout per hop.
- **Safe Interruption**: Respects thread interruption and releases underlying connections and pooled resources promptly.

### Configuration Properties (`app.ssrf` in `application.yaml`)
| Property | Default | Description |
|---|---|---|
| `app.ssrf.connect-timeout` | `5s` | Socket connection establishment timeout |
| `app.ssrf.request-timeout` | `10s` | Per-hop request timeout |
| `app.ssrf.probe-timeout` | `1500ms` | Per-hop timeout for 404 tech probe |
| `app.ssrf.overall-deadline` | `15s` | Total deadline covering all redirect hops |
| `app.ssrf.probe-overall-deadline` | `2500ms` | Total deadline for probe requests |
| `app.ssrf.max-redirects` | `5` | Maximum redirect hops allowed |
| `app.ssrf.max-html-body-bytes` | `2097152` (2 MB) | Streaming limit for HTML body |
| `app.ssrf.max-probe-body-bytes` | `102400` (100 KB) | Streaming limit for probe body |
| `app.ssrf.max-drain-bytes` | `8192` (8 KB) | Bounded draining limit for redirect responses |

### Running SSRF Regression Tests
Run the deterministic SSRF test suite:
```bash
./mvnw test -Dtest="IpAddressClassifierTest,DnsRebindingRegressionTest,SafeOutboundHttpLimitsTest,SafeOutboundHttpServiceTest,SafeOutboundHttpServiceImplWiringTest,UrlSecurityValidatorTest,SsrfIntegrationTest"
```

### Recommended Production Deployment Controls (Defense-in-Depth)
While application-level controls prevent SSRF at the application layer, production deployments should supplement these with network and cloud egress restrictions:
1. **Network Egress Firewall / Security Groups**: Restrict outbound egress from the backend cluster so nodes can only reach the public internet via NAT Gateway, and explicitly drop traffic to private RFC 1918 subnets and cloud metadata (`169.254.169.254`).
2. **Cloud Metadata Protection**: Enforce IMDSv2 (e.g. AWS `http-tokens: required` with `http-put-response-hop-limit: 1`) on backend EC2/EKS instances to prevent containerized workloads from accessing host instance credentials.
3. **Dedicated Egress Proxy**: For high-security environments, route all outbound HTTP requests through a hardened forward proxy (e.g. Squid/Envoy) with an explicit domain whitelist or DNS firewall.

### Known Limitations & Residual Risks
- Public Cloud Multi-Tenancy: If an organization hosts internal applications on public IPs or shared multi-tenant SaaS domains without mutual TLS or application-level authentication, public egress may still reach those services.
- Application-level controls cannot replace network-level perimeter segmentation.

## Contributing

1. Fork and create a feature branch
2. Make focused changes
3. Run lint/tests locally
4. Open a pull request
