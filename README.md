<div align="center">

# 🔥 HotDrop V2

### Showcase Live Software. Not Just Repositories.

A full-stack developer platform where builders publish live deployed projects, automatically verify that their links work, detect tech stacks, connect with other developers, and track project uptime in real time.

![Java](https://img.shields.io/badge/Java-21-orange?style=for-the-badge&logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)
![React](https://img.shields.io/badge/React-19-61DAFB?style=for-the-badge&logo=react&logoColor=black)
![Vite](https://img.shields.io/badge/Vite-8-646CFF?style=for-the-badge&logo=vite&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Database-4169E1?style=for-the-badge&logo=postgresql&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-Cache%20%26%20Rate%20Limit-DC382D?style=for-the-badge&logo=redis&logoColor=white)
![Tailwind CSS](https://img.shields.io/badge/Tailwind%20CSS-4-06B6D4?style=for-the-badge&logo=tailwindcss&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Ready-2496ED?style=for-the-badge&logo=docker&logoColor=white)

[![Live Demo](https://img.shields.io/badge/Live%20Demo-Visit%20HotDrop%20V2-FF6B00?style=for-the-badge&logo=vercel&logoColor=white)](https://hot-drop-v2-eight.vercel.app/)

[Live Demo](https://hot-drop-v2-eight.vercel.app/) • [Explore Features](#-key-features) • [Architecture](#-system-architecture) • [API Overview](#-api-overview) • [Setup Guide](#-installation-and-setup-guide) • [Author](#-author)

</div>

---

## 📖 Introduction

**HotDrop V2** is a full-stack web app built for developers who want to share **working, live web applications** instead of only posting code links or screenshots.

When a developer submits a project:
1. HotDrop safely checks if the live URL actually responds.
2. It saves a short-lived verification flag in Redis (valid for 10 minutes) and requires it before publishing.
3. After the post is saved, a background worker detects the technologies used on the site (like React, Spring Boot, Vercel, or Tailwind CSS).
4. Every 10 minutes, a scheduler re-checks active project links and notifies the owner if a project goes down or comes back online.

The repository is a monorepo with two main apps:
- **`hotdrop-frontend`** — React + Vite web client
- **`hotdrop-backend`** — Spring Boot REST & WebSocket API

---

## 💡 Why This Project Was Built

- **GitHub** is great for hosting source code, pull requests, and version history.
- **LinkedIn** is great for career updates and professional networking.
- **HotDrop V2** focuses on the **live app layer** — helping developers and recruiters quickly see working software, check if a demo link is still online, see what tech stack powers it, and share one clean link or QR code.

Building this gave me hands-on experience implementing production-style backend engineering patterns:
- Stateless JWT auth with HttpOnly cookies, SHA-256 hashed refresh-token families with reuse detection, and `logout-all` session revocation
- Cross-site CSRF protection (double-submit token + `Origin`/`Referer` verification) and multi-tab frontend refresh coordination
- OAuth2 social login (Google & GitHub) with safe password-verified account linking
- Connection-layer **SSRF protection** (including DNS rebinding defense)
- Distributed caching and rate limiting with Redis (plus Caffeine local-memory fallbacks and trusted-proxy IP extraction)
- Real-time notifications via WebSocket (STOMP + SockJS)
- Observability with Spring Actuator, Prometheus, and Grafana

---

## ✨ Key Features

| Feature | What It Does |
| :--- | :--- |
| **🚀 Project Drops** | Upload multiple screenshots (stored on Cloudinary), add title, description, tags, and a live URL. Failed uploads are cleaned up automatically. |
| **✅ Required Link Verification** | Before creating a post, HotDrop checks that the live URL responds and stores a **single-use, user-scoped Redis token** (`verified_link:<user>:<url>`, 10-minute TTL). |
| **🔍 Auto Tech-Stack Detection** | After a post is published, an async worker fetches the site safely and uses **Jsoup** to detect 50+ technologies and hosts (see list below). |
| **📡 Uptime Tracking & Alerts** | A background scheduler checks active project URLs every **10 minutes**. If a site goes down or comes back up, the owner gets both an **in-app notification** and an **email alert**. |
| **📰 Public Feed & Search** | Browse a paginated feed with sorting (`createdAt`, `likeCount`, `commentCount`, `title`), keyword search, likes, soft-deletable comments, and shareable slugs. |
| **📲 Share Links & QR Codes** | Every post gets a unique share URL (`/posts/share/:slug`) and a downloadable/scannable **QR code** (`qrcode.react`) — handy for resumes and portfolios. |
| **👤 Profiles & Social Graph** | Claim a unique `@hotdropId`, update bio/links/avatar (with image cropping), follow or unfollow builders, and search users with top-5 suggestions. |
| **🔔 Live Notifications** | Real-time notifications pushed over **STOMP/SockJS** WebSockets (with a 30-second polling fallback) for likes, comments, follows, and link status changes. Supports mark-read, mark-all-read, dismiss, and dismiss-all. |
| **📊 Developer Analytics Dashboard** | Shows total drops, live vs. dead drops, overall link health percentage, total likes, total comments, and top detected tech stacks. |
| **🔐 Dual Auth (Email + OAuth2)** | Sign up with email verification, log in with password or **Google / GitHub**, reset passwords via OTP (auto-invalidates after 5 wrong tries), link/unlink social accounts, set/change passwords, and log out across all devices. |
| **🛡️ Cross-Site CSRF & Multi-Tab Sync** | Double-submit `XSRF-TOKEN` / `X-XSRF-TOKEN` + `Origin`/`Referer` check for cross-origin SPAs, paired with frontend Web Locks & `BroadcastChannel` sync so multiple open tabs share token refreshes and logouts cleanly. |
| **🛡️ SSRF Defense-in-Depth** | Blocks private IPs, localhost, cloud metadata endpoints, bad redirects, huge responses, and DNS rebinding attacks whenever HotDrop visits a user URL. |
| **⚡ Caching & Rate Limiting** | Redis caches hot queries (feed, posts, comments, profiles, search) and powers Bucket4j per-user / per-IP rate limiting with trusted-proxy IP extraction and Caffeine in-memory fallbacks when Redis is unavailable. |
| **📧 Contact Page** | Frontend contact form powered by **EmailJS**. |
| **📈 Monitoring & API Docs** | Swagger UI (`/swagger-ui.html`), Actuator health checks, and Prometheus metrics with optional Grafana dashboards via Docker Compose. |

<details>
<summary><b>Technologies detected automatically by <code>TechStackDetectorServiceImpl</code></b></summary>

- **Core:** HTML, CSS, JavaScript, TypeScript, WebAssembly
- **Hosting / CDN:** Vercel, Netlify, Render, Railway, Fly.io, Cloudflare, AWS CloudFront, GitHub Pages
- **Frontend:** React, Next.js, Remix, Gatsby, Vue.js, Nuxt.js, Svelte, SvelteKit, Angular, Astro, SolidJS, Vite, Webpack
- **UI Libraries:** Tailwind CSS, Bootstrap, Material UI, Chakra UI, Ant Design, Lucide
- **Backend / Languages:** Java, Spring Boot, Quarkus, Python, Django, FastAPI, Flask, Node.js, Express, Bun, Deno, PHP, Laravel, Ruby, Ruby on Rails, .NET, C#, Go, Rust, C++, Wt (C++)
- **BaaS / APIs:** Supabase, Firebase, Appwrite, GraphQL

</details>

---

## 🛠️ Tech Stack

### Backend (`hotdrop-backend`)
![Java 21](https://img.shields.io/badge/Java-21-ED8B00?style=flat-square&logo=openjdk&logoColor=white)
![Spring Boot 3.5.16](https://img.shields.io/badge/Spring%20Boot-3.5.16-6DB33F?style=flat-square&logo=springboot&logoColor=white)
![Spring Security](https://img.shields.io/badge/Spring%20Security-JWT%20%2B%20OAuth2-6DB33F?style=flat-square&logo=springsecurity&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-JPA%20%2B%20Flyway-4169E1?style=flat-square&logo=postgresql&logoColor=white)
![Redis](https://img.shields.io/badge/Redis-Lettuce-DC382D?style=flat-square&logo=redis&logoColor=white)
![Bucket4j](https://img.shields.io/badge/Bucket4j-8.10.1-blue?style=flat-square)
![Cloudinary](https://img.shields.io/badge/Cloudinary-Images-3448C5?style=flat-square&logo=cloudinary&logoColor=white)
![Prometheus](https://img.shields.io/badge/Prometheus-Micrometer-E6522C?style=flat-square&logo=prometheus&logoColor=white)

- **Core:** Java 21, Spring Boot 3.5.16, Spring Web, Spring Validation, Spring AOP
- **Security & Auth:** Spring Security, OAuth2 Client (Google & GitHub), JJWT 0.12.7, BCrypt, custom `CsrfProtectionFilter`, SHA-256 token hashing (`TokenHashUtils`)
- **Database:** PostgreSQL, Spring Data JPA (Hibernate `ddl-auto: validate`), Flyway (19 SQL migrations)
- **Caching & Rate Limiting:** Redis (Spring Cache + `RedisTemplate`), Bucket4j 8.10.1 (`bucket4j-redis`), Caffeine (local fallback for token blacklist & fail-open rate limits)
- **Real-time & Async:** Spring WebSocket (STOMP + SockJS), `@Async` thread pool
- **Outbound HTTP & Parsing:** Apache HttpComponents 5 (custom IP-pinning client), Jsoup 1.17.2
- **Media & Email:** Cloudinary (`cloudinary-http5` 2.0.0), Brevo HTTP API via `RestClient`
- **Utilities & Docs:** Slugify 3.0.7, ModelMapper 3.2.4, Lombok, Springdoc OpenAPI / Swagger UI 2.8.9, `spring-dotenv` 4.0.0
- **Observability:** Spring Boot Actuator, Micrometer Prometheus Registry

### Frontend (`hotdrop-frontend`)
![React 19](https://img.shields.io/badge/React-19.2-61DAFB?style=flat-square&logo=react&logoColor=black)
![Vite 8](https://img.shields.io/badge/Vite-8.1-646CFF?style=flat-square&logo=vite&logoColor=white)
![Tailwind CSS 4](https://img.shields.io/badge/Tailwind%20CSS-4.3-06B6D4?style=flat-square&logo=tailwindcss&logoColor=white)
![Zustand](https://img.shields.io/badge/Zustand-5-443E38?style=flat-square)
![Axios](https://img.shields.io/badge/Axios-1.18-5A29E4?style=flat-square&logo=axios&logoColor=white)

- **UI & Routing:** React 19, Vite 8, React Router DOM 7, Tailwind CSS 4, Framer Motion, Lucide React, React Icons
- **State & Networking:** Zustand 5, Axios (with Web Locks multi-tab refresh coordination, `BroadcastChannel` auth sync, automatic CSRF header handling, and rate-limit/banned handling), `@stomp/stompjs` + `sockjs-client`
- **Extras:** `qrcode.react`, `react-share`, `react-markdown`, `canvas-confetti`, `date-fns`, `react-toastify` / `react-hot-toast`, `@emailjs/browser`

### DevOps & Monitoring
- Docker (multi-stage build, Java 21 JRE, non-root user)
- Docker Compose (Redis, Prometheus, Grafana)
- Vercel (`vercel.json` SPA routing rewrite for frontend)

---

## 🏗️ System Architecture

```mermaid
flowchart LR
    User["Developer Browser"] --> FE["React + Vite Frontend\n(hotdrop-frontend)"]
    FE -->|"REST API + HttpOnly Cookies"| API["Spring Boot API\n(hotdrop-backend)"]
    FE <-->|"STOMP / SockJS (/ws)"| WS["WebSocket Broker"]

    subgraph Backend["Spring Boot Backend"]
        API --> CSRF["CsrfProtectionFilter\n(Origin + Double-Submit)"]
        CSRF --> Sec["Security Filter Chain\n(JWT + OAuth2)"]
        Sec --> RL["Bucket4j Rate Limiter\n(AOP + Caffeine Fallback)"]
        RL --> Svc["Service Layer\n(Auth, Post, User, Notif, Dashboard)"]
        Svc --> Async["Async Workers\n(Tech Detection)"]
        Sched["Schedulers (every 10m)\n(Link Tracker & Token Cleanup)"] --> SafeHTTP["SSRF-Hardened HTTP Client\n(DNS & IP Pinning)"]
        Async --> SafeHTTP
        Svc --> SafeHTTP
        Svc --> WS
    end

    Svc --> PG[("PostgreSQL\n(Flyway V1–V19)")]
    Svc --> Redis[("Redis\n(Cache, Blacklist, Link Proof, Rate Limits)")]
    RL --> Redis
    Svc --> Cloud["Cloudinary\n(Images)"]
    Svc --> Brevo["Brevo Email API\n(Verify, OTP, Alerts)"]
    SafeHTTP --> Web["Live Project URLs"]
    Prom["Prometheus"] -->|"Scrape /actuator/prometheus"| API
    Graf["Grafana"] --> Prom
```

---

## 📁 Project Folder Structure

```text
HotDrop-V2/
├── README.md
├── hotdrop-backend/
│   ├── Dockerfile                    # Multi-stage Java 21 container build
│   ├── docker-compose.yml            # Local Redis, Prometheus, and Grafana stack
│   ├── .env.example                  # Backend environment variable template
│   ├── pom.xml                       # Maven dependencies and build plugins
│   ├── monitoring/
│   │   └── prometheus.yml            # Prometheus scrape configuration
│   └── src/
│       ├── main/
│       │   ├── java/com/arjun/hotdrop_backend/
│       │   │   ├── annotation/       # @RateLimited annotation
│       │   │   ├── aspect/           # RateLimitAspect (Bucket4j + Caffeine fallback & proxy IP check)
│       │   │   ├── config/           # Security, Redis, Bucket4j, WebSocket, OpenAPI, Async, Cloudinary, Cookie
│       │   │   ├── controller/       # REST controllers (Auth, OAuth2, Post, User, Notification, Dashboard, Root)
│       │   │   ├── dto/              # Request and response DTOs
│       │   │   ├── entity/           # JPA entities (12 tables)
│       │   │   ├── enums/            # AuthProvider, NotificationType, RoleType
│       │   │   ├── error/            # GlobalExceptionHandler & custom exceptions
│       │   │   ├── filter/           # CsrfProtectionFilter, JwtAuthenticationFilter & RequestIdFilter
│       │   │   ├── mapper/           # Entity-to-DTO mappers
│       │   │   ├── repository/       # Spring Data JPA repositories
│       │   │   ├── scheduler/        # LinkTrackingScheduler & TokenCleanupScheduler
│       │   │   ├── security/
│       │   │   │   ├── oauth2/       # Google/GitHub OAuth2 & account-linking logic
│       │   │   │   └── ssrf/         # URL validator, IP classifier, IP-pinned HTTP client
│       │   │   ├── service/          # Service interfaces & implementations
│       │   │   └── utils/            # Cookie, Mask, Redis eviction, Slugify, TokenHash, UserAgent helpers
│       │   └── resources/
│       │       ├── application.yaml  # Spring Boot configuration
│       │       └── db/migration/     # Flyway migrations (V1 to V19)
│       └── test/                     # JUnit 5 & Mockito unit/integration tests
└── hotdrop-frontend/
    ├── env.example                   # Frontend environment variable template
    ├── package.json                  # npm dependencies and scripts
    ├── vercel.json                   # SPA rewrite rule for Vercel
    ├── vite.config.js                # Vite configuration
    └── src/
        ├── api/Api.js                # Axios client (multi-tab refresh lock, BroadcastChannel, CSRF)
        ├── components/               # Layout, post cards, modals, notifications, common UI
        ├── constants/                # Topic filters & static constants
        ├── hooks/                    # usePaginatedFetch
        ├── pages/                    # Feed, CreatePost, Search, Profile, Analytics, Settings, Auth, About, Contact
        ├── store/                    # Zustand stores (auth, feed, notifications)
        ├── toast/                    # Toast notification helpers
        └── utils/                    # Date formatting & first-visit helpers
```

---

## ⚙️ How the Application Works

### 1. Publishing a Verified Project Drop
```mermaid
sequenceDiagram
    actor Dev as Developer
    participant FE as React Frontend
    participant API as PostController / PostServiceImpl
    participant Safe as SSRF-Safe HTTP Client
    participant R as Redis
    participant C as Cloudinary
    participant DB as PostgreSQL
    participant Async as PostAsyncServiceImpl

    Dev->>FE: Enter project URL and click Verify
    FE->>API: POST /posts/verify-link
    API->>Safe: Validate URL & send HEAD (fallback GET)
    Safe-->>API: Live (HTTP 2xx)
    API->>R: SET verified_link:user:url = "LIVE" (TTL 10m)
    API-->>FE: Live status + preview detected tags

    Dev->>FE: Fill details, add images, submit
    FE->>API: POST /posts/create (multipart/form-data)
    API->>R: Check verified_link:user:url exists
    API->>C: Upload images (auto-cleanup on failure)
    API->>DB: Save Post & PostImage rows
    Note over API,R: Inside afterCommit()
    API->>R: DELETE verified_link key (single-use)
    API->>Async: Detect full tech stack & update tags
    API-->>FE: 201 Created
```

### 2. Real-Time Notifications & Uptime Checks
- When someone **likes**, **comments**, or **follows**, `NotificationServiceImpl` saves the notification in PostgreSQL and sends it immediately over STOMP to `/user/{hotdropId}/queue/notifications`.
- On the frontend, `useNotificationStore` listens on `/ws` via SockJS and also polls every 30 seconds as a fallback.
- `LinkTrackingScheduler` runs every **10 minutes** (`fixedDelay = 600000`), checks unique active project URLs in batches of 5 (with a 3-second pause between batches), and sends both an **in-app notification** and a **Brevo email alert** when a project changes from live to dead (or recovers).
- `TokenCleanupScheduler` also runs every **10 minutes** to delete expired refresh tokens from PostgreSQL.

### 3. Frontend Routing Highlights
First-time visitors are redirected to `/why-hotdrop` before seeing the feed. Key pages include:
- `/` and `/feed` — Global project feed
- `/search` — Search posts & developers
- `/analytics` (or `/developer/dashboard`) — Developer health metrics
- `/profile/me` and `/user/userprofile/:hotdropId` — Profiles
- `/posts/share/:postId` and `/posts/:postId` — Public share pages
- `/settings` — Password & connected OAuth2 accounts
- `/login`, `/signup`, `/oauth2/redirect`, `/forgot-password`, `/auth/verify-email` — Auth pages
- `/why-hotdrop` and `/contact` — Product overview, FAQ, and contact form

---

## 🔐 Authentication and Security Overview

### Stateless Cookie-Based Auth & Refresh Token Hardening
- Login issues a short-lived **JWT access token** (`accessToken`, `Path=/`, 15-minute default) and an opaque **refresh token** (`refreshToken`, `Path=/auth`, 7-day default), both stored in **HttpOnly cookies** (`LoginResponseDto` returns user metadata only — raw tokens are never sent in JSON).
- **Strict JWT Claims (`JwtServiceImpl`):** Tokens include `iss` (`hotdrop-backend`), `aud` (`hotdrop-app`), `jti`, and a `purpose` claim (`ACCESS_TOKEN` vs `EMAIL_VERIFICATION`), so email-verification tokens cannot authenticate API routes.
- **Hashed Refresh Token Families & Reuse Detection (`V18` + `RefreshTokenServiceImpl`):**
  - Raw refresh tokens are never persisted; PostgreSQL stores only their **SHA-256 hex digest** (`token_hash`) via `TokenHashUtils`.
  - Each login starts a `family_id`. Calling `POST /auth/refresh` locks the row (`PESSIMISTIC_WRITE`), stamps `used_at`, and issues a new token in the same family.
  - Presenting an already-used or revoked token triggers **reuse detection** and revokes the entire token family (`revokeFamily`), forcing re-authentication.
- **Session Revocation & Account Protection:**
  - Changing, setting, or resetting a password, or calling `POST /auth/logout-all`, deletes all refresh tokens for that user. Changing `@hotdropId` in profile updates rotates both cookies and blacklists the prior access token.
  - Password reset OTPs track `failed_attempts` and automatically invalidate after **5 wrong attempts**.
  - Banned users are blocked in `JwtAuthenticationFilter` and `RefreshTokenServiceImpl` with `403 Forbidden` (`errorCode: ACCOUNT_BANNED`) and immediate token cleanup.
- **Redis Blacklist with Caffeine Fallback (`TokenBlacklistServiceImpl`):** On `POST /auth/logout`, the access token's SHA-256 hash is blacklisted in Redis for its remaining TTL (with a bounded `50,000`-entry, 1-hour Caffeine fallback cache if Redis is temporarily down), the refresh token family is deleted, and cookies (including legacy `Path=/` refresh cookies) are cleared.
- Global `isLoggedIn` state was removed in migration `V14` to support true multi-device sessions.

### Cross-Site CSRF Protection & Multi-Tab Frontend Sync
- **Double-Submit + Origin Check (`CsrfProtectionFilter`):** State-changing requests (`POST`, `PUT`, `PATCH`, `DELETE`) verify `Origin`/`Referer` against `FRONTEND_URL` and require matching `XSRF-TOKEN` cookie and `X-XSRF-TOKEN` header values (except pure `Authorization: Bearer ...` clients with no auth cookies). `GET /auth/csrf` and `X-CSRF-Token` response headers let cross-origin SPAs (e.g. Vercel → Render) retrieve the token cleanly.
- **Multi-Tab Coordination (`Api.js` & `useAuthStore.js`):**
  - Uses Web Locks (`navigator.locks` on `hotdrop_refresh_lock`) and `BroadcastChannel` (`hotdrop_auth_sync`) so multiple open tabs share one `/auth/refresh` call instead of colliding and triggering false-positive reuse revocation.
  - Syncs logouts across tabs, auto-fetches/retries CSRF tokens, uses a `localStorage` session hint (`hotdrop_has_session`) to skip refresh calls for guests, and excludes password-verification `401` errors (`/auth/change-password`, `/users/oauth2/unlink`) from logging the user out.

### OAuth2 Login & Safe Account Linking (Google & GitHub)
- After Google/GitHub login succeeds, the backend does **not** put JWTs in the redirect URL. Instead, it creates a **one-time Redis exchange code** (60-second TTL) and redirects to `/oauth2/redirect?code=...`.
- The frontend exchanges that code via `POST /auth/oauth2/exchange` to receive HttpOnly cookies.
- If an OAuth email matches an existing password account, the user must confirm ownership with their password via `POST /auth/oauth2/link` (using a 5-minute link token) before accounts are linked.
- Account settings let users set/change passwords and link or unlink providers.

### Rate Limiting & Trusted Proxy IP Extraction
- Endpoints annotated with `@RateLimited` are protected by **`RateLimitAspect`** using **Bucket4j + Redis**.
- Limits are scoped by logged-in username (`USER:<hotdropId>`) or client IP (`IP:<addr>`). Proxy headers (`X-Forwarded-For`, `X-Real-IP`) are honored only when `remoteAddr` is a trusted proxy (loopback, site-local, link-local, or CGNAT `100.64.0.0/10` such as Render) to prevent header spoofing.
- Auth lifecycle endpoints with `failOpen = true` (`/auth/refresh`, `/auth/logout`, `/auth/logout-all`) fall back to local Caffeine token buckets if Redis is unreachable. Exceeded requests return HTTP `429 Too Many Requests`, which triggers a toast message on the frontend.

### SSRF Protection & Outbound HTTP Safety
Whenever HotDrop visits a user-submitted URL (verification, tech detection, async worker, or 10-minute uptime tracker), it uses a layered defense:
1. **`UrlSecurityValidator` & `IpAddressClassifier`:** Allows only `http`/`https`; blocks embedded credentials (`user:pass@`), local/internal hostnames & TLDs (`.local`, `.internal`, `localhost`, `metadata.google.internal`, etc.), alternate IP encodings, and private/loopback/link-local/cloud-metadata IPv4 & IPv6 ranges.
2. **`SafeDnsHttpClient` & `HardenedHttpClientConnectionOperator`:** Uses Apache HttpComponents 5 with thread-local **IP pinning** (`ConnectionPinningContext`). Right before opening the socket, it re-checks that the target IP is allowed and matches the pre-validated IP — stopping **DNS rebinding (TOCTOU)** attacks. Standard TLS certificate and hostname checks stay enabled.
3. **`SafeOutboundHttpServiceImpl`:** Disables automatic redirects and validates every redirect hop manually (max 5 hops, detects loops). Caps HTML body reads (`2 MB`, `100 KB` for probes), bounds redirect draining (`8 KB`), and enforces total deadlines (`15s` overall, `2.5s` for probes).

#### `app.ssrf` Configuration Defaults (`application.yaml`)
| Property | Default | Purpose |
| :--- | :--- | :--- |
| `app.ssrf.connect-timeout` | `5s` | Socket connect timeout |
| `app.ssrf.request-timeout` | `10s` | Per-hop request timeout |
| `app.ssrf.probe-timeout` | `1500ms` | Per-hop 404 tech-probe timeout |
| `app.ssrf.overall-deadline` | `15s` | Total deadline across all redirect hops |
| `app.ssrf.probe-overall-deadline` | `2500ms` | Total deadline for probe requests |
| `app.ssrf.max-redirects` | `5` | Maximum manual redirect hops |
| `app.ssrf.max-html-body-bytes` | `2097152` (2 MB) | Max HTML response size |
| `app.ssrf.max-probe-body-bytes` | `102400` (100 KB) | Max probe response size |
| `app.ssrf.max-drain-bytes` | `8192` (8 KB) | Max bytes drained on redirects |

---

## 🗄️ Database Design and Relationships

PostgreSQL schema is managed by **Flyway** (`V1` through `V19`) with Hibernate set to `ddl-auto: validate`. Key additions and performance indexes include:
- **`V18` Security Hardening:** Replaces plaintext refresh tokens with SHA-256 `token_hash` (unique), `family_id`, `used_at`, `revoked`, and `created_at` on `refresh_tokens`, plus `failed_attempts` on `otp_verifications`.
- **`V19` & `V13` Index Optimizations:** GIN index on `posts.tags`, composite `(is_link_dead, last_checked)` for the link tracker, `(user_id, created_at DESC)` on `posts`, `post_likes(post_id)`, `comments(user_id)`, `notifications(sender_id)`, partial index on active comments (`WHERE deleted = FALSE`), and partial index on active unread notifications (`WHERE is_read = FALSE AND dismissed = FALSE`).

```mermaid
erDiagram
    users ||--o{ user_roles : has
    roles ||--o{ user_roles : assigned_to
    users ||--o{ user_oauth_accounts : links
    users ||--o{ refresh_tokens : owns
    users ||--o{ posts : creates
    posts ||--o{ post_images : contains
    users ||--o{ post_likes : gives
    posts ||--o{ post_likes : receives
    users ||--o{ comments : writes
    posts ||--o{ comments : has
    users ||--o{ follows : follower
    users ||--o{ follows : following
    users ||--o{ notifications : receives
    users ||--o{ notifications : sends
    users ||--o{ user_image_history : archives

    users {
        uuid id PK
        varchar hotdrop_id UK
        varchar email UK
        varchar password "nullable for OAuth-only"
        boolean banned
        boolean email_verified
        varchar auth_provider
    }
    refresh_tokens {
        uuid id PK
        varchar token_hash UK
        uuid family_id
        timestamptz expiry_date
        timestamptz used_at
        boolean revoked
        uuid user_id FK
    }
    posts {
        uuid id PK
        varchar title
        text description
        varchar project_url
        varchar share_url UK
        boolean is_link_dead
        timestamp last_checked
        varchar_array tags "GIN indexed"
        uuid user_id FK
    }
    comments {
        uuid id PK
        text text
        boolean deleted "soft delete"
        uuid user_id FK
        uuid post_id FK
    }
    notifications {
        uuid id PK
        varchar type "LIKE/COMMENT/FOLLOW/PROJECT_DEAD/PROJECT_LIVE"
        boolean is_read
        boolean dismissed
        uuid reference_id
        uuid recipient_id FK
        uuid sender_id FK
    }
    otp_verifications {
        uuid id PK
        varchar email UK
        varchar otp_hash
        timestamp expiry_date
        int failed_attempts
    }
```

> **Note:** `otp_verifications` is a standalone table keyed by unique `email` (no foreign key to `users`). All other user-owned tables use `ON DELETE CASCADE`.

---

## 🌐 API Overview

Interactive documentation is available at **`/swagger-ui.html`** (OpenAPI JSON at `/v3/api-docs`).

### Health & System
| Method | Endpoint | Auth | Notes |
| :--- | :--- | :--- | :--- |
| `GET` / `HEAD` | `/` | Public | Service status & version (`HotDrop API`, `2.0`) |
| `GET` / `HEAD` | `/health` | Public | Simple uptime check |
| `GET` | `/actuator/health`, `/actuator/metrics`, `/actuator/prometheus` | Public | Observability endpoints |

### Authentication & OAuth2
| Method | Endpoint | Auth | Rate Limit | Notes |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/auth/csrf` | Public | — | Return/issue `XSRF-TOKEN` cookie & `X-CSRF-Token` header |
| `POST` | `/auth/signup` | Public | 5 / 5m | Register new user |
| `GET` | `/auth/verify-email?token=...` | Public | 3 / 1m | Verify email address |
| `POST` | `/auth/resend-email` | Public | 2 / 5m | Resend verification email |
| `POST` | `/auth/login` | Public | 10 / 1m | Login; sets `HttpOnly` cookies (`refreshToken` scoped to `Path=/auth`) |
| `POST` | `/auth/refresh` | Cookie | 20 / 1m (`failOpen`) | Rotate refresh token (single-use family with reuse detection) |
| `POST` | `/auth/forgot-password` | Public | 3 / 5m | Send password-reset OTP |
| `POST` | `/auth/verify-otp` | Public | 4 / 1m | Reset password with OTP & revoke all sessions (max 5 wrong tries) |
| `POST` | `/auth/logout` | Cookie | 20 / 1m (`failOpen`) | Blacklist JWT, revoke token family, clear cookies |
| `POST` | `/auth/logout-all` | Auth | 10 / 1m (`failOpen`) | Blacklist JWT, revoke all user refresh tokens, clear cookies |
| `POST` | `/auth/set-password` | Auth | 5 / 1m | Add password to OAuth account & revoke existing sessions |
| `POST` | `/auth/change-password` | Auth | 5 / 1m | Change password & revoke existing sessions |
| `GET` | `/oauth2/authorization/{provider}` | Public | — | Start `google` or `github` OAuth2 |
| `POST` | `/auth/oauth2/exchange` | Public | 10 / 1m | Exchange 60s code for cookies |
| `POST` | `/auth/oauth2/link` | Public | 5 / 1m | Link OAuth using password proof |
| `GET` | `/users/oauth2/accounts` | Auth | — | List linked OAuth accounts |
| `DELETE` | `/users/oauth2/unlink/{provider}` | Auth | — | Disconnect a provider |

### Posts & Feed
| Method | Endpoint | Auth | Rate Limit | Notes |
| :--- | :--- | :--- | :--- | :--- |
| `POST` | `/posts/verify-link` | Auth | 10 / 1m | Check live URL & store 10m Redis proof |
| `POST` | `/posts/create` | Auth | 3 / 1m | Create post (requires verified URL + images) |
| `DELETE` | `/posts/delete-post/{postId}` | Auth | — | Delete own post (archives images) |
| `GET` | `/posts/feed` | Public | 60 / 1m | Paginated feed (`page`, `size`, `sortBy`, `direction`, `search`) |
| `GET` | `/posts/get-post-by-postId/{postId}` | Public | — | Get single post by UUID |
| `GET` | `/posts/share-post/{shareUrl}` | Public | — | Get post by share slug or UUID |
| `GET` | `/posts/get-user-post/{userId}` | Public | — | Get a user's paginated posts |
| `POST` | `/posts/like-post/{postId}` | Auth | 30 / 1m | Toggle like |
| `GET` | `/posts/{postId}/get-who-likes-post` | Public | — | Users who liked a post |
| `POST` | `/posts/comment-to-post/{postId}` | Auth | 10 / 1m | Add comment |
| `GET` | `/posts/get-comment-by-post-id/{postId}` | Public | — | Paginated comments |
| `DELETE` | `/posts/delete-comment/{commentId}` | Auth | — | Soft-delete comment (owner or post owner) |
| `POST` | `/posts/test-tracker` | Auth | — | Manually trigger the link tracker |

### Users, Notifications & Analytics
| Method | Endpoint | Auth | Rate Limit | Notes |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/users/me` | Auth | — | Current logged-in user |
| `GET` | `/users/search/{hotdropId}` | Public | 30 / 1m | Fetch user profile by handle |
| `GET` | `/users/suggestions/{query}` | Public | 45 / 1m | Top-5 user suggestions |
| `PUT` | `/users/update-profile` | Auth | 5 / 1m | Update own profile (multipart) |
| `PUT` | `/users/update-profile/{userIdFromParams}` | Auth | 5 / 1m | Update profile (must match caller) |
| `POST` | `/users/follow` | Auth | 20 / 1m | Toggle follow / unfollow |
| `GET` | `/users/{userId}/get-all-followers` | Public | — | Paginated followers |
| `GET` | `/users/{userId}/get-all-following` | Public | — | Paginated following |
| `GET` | `/notifications` | Auth | — | Paginated active notifications |
| `GET` | `/notifications/unread-count` | Auth | — | Unread notification count |
| `PUT` | `/notifications/{id}/read` | Auth | — | Mark one notification read |
| `PUT` | `/notifications/mark-all-read` | Auth | — | Mark all notifications read |
| `PUT` | `/notifications/{id}/dismiss` | Auth | — | Dismiss one notification |
| `PUT` | `/notifications/dismiss-all` | Auth | — | Dismiss all notifications |
| `GET` | `/api/v1/developer/dashboard/stats` | Auth | 15 / 1m | Portfolio health & engagement stats |

> **Current Status Note:** `SecurityConfig` reserves `/admin/**` for users with `ROLE_ADMIN`, and the `ADMIN` role is seeded in Flyway `V3`, but no `/admin` controller endpoints are implemented yet.

---

## 📦 Installation and Setup Guide

### Prerequisites
- **Java 21** (JDK)
- **PostgreSQL** (running locally or hosted)
- **Redis** (standalone — you can run it via Docker Compose below)
- **Node.js** (LTS) & **npm**
- **Docker** *(optional, for Redis / Prometheus / Grafana or containerized backend)*

### 1. Clone the repository
```bash
git clone https://github.com/arjunkumarpandey45/HotDrop-V2.git
cd HotDrop-V2
```

### 2. Copy the environment templates
Notice that the backend template has a leading dot (`.env.example`) while the frontend template does not (`env.example`):

```bash
cp hotdrop-backend/.env.example hotdrop-backend/.env
cp hotdrop-frontend/env.example hotdrop-frontend/.env
```

---

## 🔑 Environment Variables

### Backend (`hotdrop-backend/.env`)
```env
# Database (PostgreSQL)
POSTGRES_SQL_URI=jdbc:postgresql://localhost:5432/hotdrop
POSTGRES_SQL_USER=your_db_user
POSTGRES_SQL_PASS=your_db_password

# Redis (use REDIS_URL or REDIS_HOST + REDIS_PORT)
REDIS_HOST=localhost
REDIS_PORT=6379
REDIS_URL=redis://localhost:6379
REDIS_EXPIRY_TIME=10m
# Optional: REDIS_SSL_ENABLED=false

# JWT & Token Expirations (milliseconds)
SECRET_KEY=your_long_random_jwt_secret
JWT_EXPIRY=900000
EMAIL_TOKEN_EXPIRY=86400000
REFRESH_TOKEN_EXPIRATION=604800000

# Frontend URL (CORS & OAuth2 redirect; comma-separated origins supported)
FRONTEND_URL=http://localhost:5173
# Optional cookie overrides for production HTTPS cross-site setups:
# COOKIE_SECURE=false
# COOKIE_SAME_SITE=Lax

# Cloudinary Image Uploads
CLOUDINARY_CLOUD_NAME=your_cloud_name
CLOUDINARY_API_KEY=your_api_key
CLOUDINARY_API_SECRET=your_api_secret
ONE_IMAGE_SIZE=5MB
TOTAL_IMAGE_SIZE=20MB

# Email Delivery (Brevo API + SMTP settings)
BREVO_API_KEY=your_brevo_api_key
SMTP_HOST=smtp.gmail.com
SMTP_PORT=587
SMTP_SECURE=false
SMTP_USER=your_sender@example.com
SMTP_PASS=your_smtp_password
MAIL_USERNAME=your_sender@example.com
MAIL_PASSWORD=your_mail_password

# OAuth2 (optional unless testing social login)
GOOGLE_CLIENT_ID=your_google_client_id
GOOGLE_CLIENT_SECRET=your_google_client_secret
GITHUB_CLIENT_ID=your_github_client_id
GITHUB_CLIENT_SECRET=your_github_client_secret

# Grafana (used by docker-compose.yml)
GRAFANA_ADMIN_USER=admin
GRAFANA_ADMIN_PASSWORD=your_strong_grafana_password
```

### Frontend (`hotdrop-frontend/.env`)
```env
VITE_BACKEND_URL=http://localhost:8080
VITE_FRONTEND_URL=http://localhost:5173
VITE_EMAILJS_PUBLIC_KEY=your_emailjs_public_key
VITE_EMAILJS_SERVICE_ID=your_emailjs_service_id
VITE_EMAILJS_TEMPLATE_ID=your_emailjs_template_id
```

---

## ▶️ How to Run the Project Locally

### 1. Start Redis (and optional Prometheus & Grafana)
From `hotdrop-backend`:
```bash
cd hotdrop-backend
docker compose up -d
```
This starts:
- **Redis** on `localhost:6379`
- **Prometheus** on `http://localhost:9090` (scrapes `host.docker.internal:8080/actuator/prometheus`)
- **Grafana** on `http://localhost:3000`

### 2. Start the Backend API
From `hotdrop-backend`:
```bash
# macOS / Linux
./mvnw spring-boot:run

# Windows
.\mvnw.cmd spring-boot:run
```
- API runs at **`http://localhost:8080`**
- Swagger UI at **`http://localhost:8080/swagger-ui.html`**
- Health check at **`http://localhost:8080/health`** or **`http://localhost:8080/actuator/health`**

Flyway automatically runs migrations `V1`–`V19` on startup.

### 3. Start the Frontend Client
In a new terminal, from `hotdrop-frontend`:
```bash
cd hotdrop-frontend
npm install
npm run dev
```
- Frontend runs at **`http://localhost:5173`**

### Useful Scripts

**Backend (`hotdrop-backend`)**
| Command | Purpose |
| :--- | :--- |
| `./mvnw spring-boot:run` | Run backend locally |
| `./mvnw test` | Run unit & integration tests |
| `./mvnw clean package` | Build executable JAR |
| `./mvnw test -Dtest="AuthControllerTest,CsrfProtectionFilterTest,RefreshTokenServiceImplTest,RefreshTokenConcurrencyAndLifecycleTest,JwtServiceImplTest,RateLimitAspectTest,TokenBlacklistServiceImplTest"` | Run auth, CSRF, refresh-rotation & rate-limit security tests |
| `./mvnw test -Dtest="IpAddressClassifierTest,DnsRebindingRegressionTest,SafeOutboundHttpLimitsTest,SafeOutboundHttpServiceTest,SafeOutboundHttpServiceImplWiringTest,UrlSecurityValidatorTest,SsrfIntegrationTest"` | Run SSRF security regression suite |

**Frontend (`hotdrop-frontend`)**
| Command | Purpose |
| :--- | :--- |
| `npm run dev` | Start Vite dev server |
| `npm run build` | Build production bundle (`dist/`) |
| `npm run preview` | Preview production build |
| `npm run lint` | Run ESLint |

---

## 🚢 Deployment Information

- **Frontend (Vercel):** Configured with `hotdrop-frontend/vercel.json` to rewrite all routes to `/index.html` for React Router SPA navigation. Set the `VITE_*` variables in your Vercel project settings.
- **Backend (Docker):** `hotdrop-backend/Dockerfile` uses a multi-stage build (`eclipse-temurin:21-jdk` → `eclipse-temurin:21-jre`), creates a non-root user (`appuser`, UID `10001`), sets `-XX:MaxRAMPercentage=75.0`, and binds to `${PORT:-8080}` with `server.forward-headers-strategy: framework` for reverse proxies.
- **Production Tip:** For cross-domain HTTPS deployments, set `COOKIE_SECURE=true`, `COOKIE_SAME_SITE=None` (if frontend and backend are on different sites), `REDIS_SSL_ENABLED=true` (when using managed TLS Redis), and supplement app-level SSRF checks with network egress firewalls / cloud metadata restrictions (IMDSv2).
- **Email Delivery:** Uses **Brevo's HTTP API** (`https://api.brevo.com/v3/smtp/email`) so transactional emails work even on hosts that block outbound SMTP ports.

---

## 🔮 Future Improvements

Realistic next steps based on the current codebase:
- Implement `/admin/**` moderation endpoints (ban/unban users, manage posts) to match the existing `ROLE_ADMIN` security rule.
- Add **Testcontainers** (or embedded Redis/PostgreSQL) so integration tests like `CompiledFeedCacheIntegrationTest` and `RedisCacheMetricsTest` run cleanly without manual local services.
- Add a **GitHub Actions CI** workflow to run `mvn test` and frontend `npm run lint` / `npm run build` on pull requests.
- Restrict `POST /posts/test-tracker` to `ADMIN` role only (or gate it behind a dev profile) so regular authenticated users cannot trigger full link scans on demand.
- Add fallback-free EmailJS environment variable handling in `ContactUs.jsx` (removing hardcoded fallback keys).
- Add automated unit tests for the frontend components, Axios refresh/CSRF interceptors, and Zustand stores.

---

## 👨‍💻 Author

**Arjun Kumar Pandey**
- Live Demo: [hot-drop-v2-eight.vercel.app](https://hot-drop-v2-eight.vercel.app/)
- GitHub: [@arjunkumarpandey45](https://github.com/arjunkumarpandey45)
- Repository: [arjunkumarpandey45/HotDrop-V2](https://github.com/arjunkumarpandey45/HotDrop-V2)

---

## 🤝 Contributing

1. Fork the repository and create a new feature branch.
2. Make focused, clean changes.
3. Run tests/lint checks locally (`./mvnw test` and `npm run lint`).
4. Open a pull request describing what you changed and why.
