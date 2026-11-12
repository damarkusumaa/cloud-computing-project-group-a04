# Rencana Capstone Cloud Computing: Kelompok A04 (Ticketing Bela Negara Festival)

> [!NOTE]
> Sumber: `Kelompok_A04.pdf`, `Cloud_Computing_Final_Capstone_Project_Guideline.docx`, `Cloud_Computing_Common_Capstone_Infrastructure_Guide.docx`, dan seluruh isi `Cloud_Computing_Common_Capstone_Infrastructure_Package.zip` (compose, scripts, templates). Spesifikasi laptop terdeteksi: **RAM 7,8 GB, 8 logical CPU**, sudah ada Docker Desktop, k3d v5.9.0 (k3s v1.35.5), kubectl, Git, JDK 21, Maven, Node. **k6 belum ada.**

---

## 1. Evaluasi Ide vs Guideline

### 1.1 Yang sudah kuat ✅

| Kriteria guideline | Status di dokumen A04 | Catatan |
|---|---|---|
| Case cocok dengan archetype | ✅ Track *Event Management* (event → registration → check-in → summary) | Ide sudah sesuai archetype resmi, jadi peluang disetujui tinggi |
| Scope 4–6 entitas | ✅ User, Event, TicketType, Order, Payment, Ticket | Sudah pas |
| 3–5 role | ✅ Pengunjung, Panitia, Petugas check-in, Admin | Perlu dipetakan ke Keycloak (lihat 2.4) |
| Satu workflow end-to-end | ✅ pesan → bayar → tiket QR → check-in | Bagus, workflow-nya punya masalah konkurensi yang **nyata** |
| Modular monolith | ✅ ADR-001 | Guideline memang menyarankan ini |
| Trust/failure boundary, quality scenario, ADR | ✅ TB-1..4, QS-01..07, ADR-001..007 | Kualitas dokumen M1 sudah di atas rata-rata |
| Bukti terukur, bukan sekadar klaim | ✅ QS-02 (overselling), QS-05 (idempotensi), QS-06 (QR ganda) | Tiga skenario ini bisa jadi **pembeda nilai** saat defense |

### 1.2 Yang kurang pas / berisiko ⚠️ dan saran penyesuaiannya

| # | Masalah | Risiko ke nilai | Saran penyesuaian |
|---|---|---|---|
| E1 | **Multi-tenancy single-tenant (ADR-006)** butuh persetujuan dosen | RPS secara eksplisit meminta "create multitenancy software". Kalau Option B ditolak di akhir, kalian harus kerja ulang | Ajukan persetujuan **minggu ini**. Siapkan dokumen *future tenant-isolation design* (tenant_id, klaim grup Keycloak, PostgreSQL RLS, rencana negative test). Fallback **A-lite**: realm sudah menyediakan grup `tenant-a`/`tenant-b`, jadi isolasi per penyelenggara bisa ditambah ±1–2 hari |
| E2 | **Payment gateway belum dipilih** | Callback dari gateway sungguhan (mis. Midtrans) butuh URL publik. Infra dosen **wajib localhost-only**; ngrok/tunnel melanggar aturan "do not expose local services" | Keputusan baru **ADR-008**: buat interface `PaymentGateway` dengan 2 implementasi: (1) **Payment Simulator** internal yang meniru format notifikasi Midtrans dengan signature SHA-512 (default, deterministik untuk QS-05), (2) opsional: Midtrans Sandbox memakai **status polling outbound** (`GET /v2/{order_id}/status`) supaya tidak butuh inbound callback |
| E3 | **QS-01: 100 VU selama 5 menit, p95 ≤ 2 s** | Di laptop 7,8 GB dengan pod limit 500m CPU, load generator dan sistem berebut resource. Hasilnya bisa gagal atau tidak representatif | Ubah jadi **target bertahap**: baseline 20 VU, lalu 50 VU. Catat titik jenuhnya. Nyatakan sebagai *hipotesis yang diuji*, bukan SLA |
| E4 | **RPO ≤ 5 menit** | Script dosen hanya `pg_dump` manual, jadi RPO 5 menit **tidak bisa dibuktikan** (critical quality gate: "no claim without evidence") | Ubah RPO menjadi "≤ interval backup terjadwal" (mis. 60 menit lewat Task Scheduler), atau jadikan WAL archiving/PITR sebagai *advanced capability* |
| E5 | **HTTPS/TLS & rate limiting** disebut di TB-1 | Infra dosen memakai HTTP lokal. Kalau diklaim tanpa bukti, nilai dipotong | Tandai sebagai *limitation*. Opsional: Traefik `Middleware` rateLimit (cocok untuk skenario flash sale) di repo GitOps |
| E6 | **Web UI dan API sebagai workload terpisah** | Template CI hanya membangun **1 image**, dan RAM terbatas | Satukan: Quarkus menyajikan API + static UI (`META-INF/resources`). Catat sebagai ADR-009 (trade-off: lebih sederhana, tapi UI dan API tidak bisa diskalakan terpisah) |
| E7 | **Stack aplikasi belum ditentukan** | Runner dosen sudah berisi Java 21/Maven, CI template mengasumsikan Quarkus (`/q/health`, `/q/metrics`) | Pakai **Quarkus**. Semua template (probe, metrics, CI) langsung cocok tanpa substitusi teknologi |
| E8 | **Bukti milestone hanya 1 file `.jpg`** | Guideline: *"Tool output is raw evidence… becomes assessment evidence only when the team explains"*. Screenshot-heavy masuk band **Adequate** | Setiap folder milestone berisi `XX_evidence.jpg` (kolase) **plus** `EVIDENCE.md` dengan 9 field (scope, owner, source/version, timestamp, method, observation, interpretation, limitation, decision supported). Template ada di bagian 3.5 |
| E9 | Milestone yang kamu daftar hanya 03, 04, 05, 07 | Bobot keempatnya = 15+15+10+10 = **50%** rubrik. Security (10%), Reliability (7,5%), FinOps (5%) tetap wajib | Tetap jalan, tapi beberapa bukti 06/08/09 akan "jatuh gratis" dari pekerjaan ini (authz test, pod-kill test, requests/limits). Bagian 3 menandai mana yang bisa dipakai ulang |

**Kesimpulan:** idenya **sudah memenuhi syarat** dan secara teknis bagus karena masalah intinya (overselling, idempotensi pembayaran, QR ganda) memang masalah konsistensi data yang relevan untuk cloud. Penyesuaian wajib: **E1, E2, E4, E8**. Sisanya penyesuaian target.

---

## 2. Rancangan Arsitektur (100% infra dosen)

### 2.1 Batasan infra yang dipatuhi

| Batasan (dari Infra Guide / SECURITY_NOTES) | Implikasi desain |
|---|---|
| Semua service **localhost-bound**, tidak boleh diekspos ke LAN | Tidak ada tunnel/ngrok, jadi payment pakai simulator/polling (E2) |
| CI **tidak boleh `kubectl apply`**, Argo CD yang melakukan reconcile | Pipeline: verify → build → Trivy → push → commit tag ke repo GitOps |
| Repo **app** dan **gitops** terpisah | `student/capstone-app` dan `student/capstone-gitops` |
| Secret asli **tidak masuk Git** | `capstone-app-secret` dibuat manual via `kubectl create secret` |
| Versi dicatat, perubahan infra dicatat alasannya | Semua tambahan (role Keycloak, ingress metrics, trim Argo CD) dicatat sebagai ADR |
| Prometheus/Grafana dinyalakan hanya saat milestone operasi | Strategi staging RAM (bagian 4) |

### 2.2 Diagram penempatan komponen

```mermaid
flowchart LR
  subgraph USERS["Client (browser di laptop)"]
    V["Pengunjung"]
    P["Panitia"]
    C["Petugas check-in"]
    A["Admin"]
  end

  subgraph HOST["Laptop Windows - Docker Desktop (semua port 127.0.0.1)"]
    subgraph COMPOSE["Docker Compose: jaringan capstone-net"]
      GITEA["Gitea :3001<br/>repo app + gitops"]
      RUNNER["Gitea Runner<br/>Java21/Maven/Docker CLI"]
      REG["Registry :5001<br/>(registry:5000 di dalam jaringan)"]
      PG[("PostgreSQL 17 :5432<br/>db capstone")]
      KC["Keycloak :8081<br/>realm capstone"]
      PROM["Prometheus :9090"]
      GRAF["Grafana :3000"]
    end

    subgraph K3D["k3d cluster 'capstone' (1 server + 1 agent)"]
      TRAEFIK["Traefik Ingress<br/>host :8088"]
      subgraph NSAPP["namespace capstone"]
        APP["Deployment capstone-app<br/>Quarkus: REST API + static UI<br/>+ Payment Simulator"]
        CM["ConfigMap"]
        SEC["Secret (manual)"]
      end
      subgraph NSARGO["namespace argocd"]
        ARGO["Argo CD"]
      end
    end
  end

  EXT["Payment Gateway Sandbox<br/>(opsional, outbound polling)"]

  USERS -->|"HTTP capstone.localhost:8088"| TRAEFIK --> APP
  USERS -->|"login OIDC (PKCE)"| KC
  APP -->|"JDBC host.k3d.internal:5432"| PG
  APP -->|"JWKS host.k3d.internal:8081"| KC
  APP -.->|"HTTPS outbound"| EXT
  CM --> APP
  SEC --> APP
  GITEA -->|"trigger job"| RUNNER
  RUNNER -->|"push image :sha"| REG
  RUNNER -->|"commit newTag"| GITEA
  ARGO -->|"poll overlays/dev"| GITEA
  ARGO -->|"reconcile"| APP
  K3D -->|"pull registry:5000"| REG
  PROM -->|"scrape /q/metrics via :8088"| TRAEFIK
  GRAF --> PROM
```

### 2.3 Penempatan dan tanggung jawab tiap komponen

| Komponen | Lokasi | Milik siapa | Peran dalam sistem ticketing |
|---|---|---|---|
| **capstone-app (Quarkus)** | k3d, ns `capstone` | Tim | Modul: `event`, `order`, `payment`, `ticket`, `checkin`, `report`. Menyajikan UI statis + REST API |
| PostgreSQL | Compose | Dosen (dipakai) | Sumber kebenaran kuota, order, pembayaran, tiket. Konkurensi ditangani di sini |
| Keycloak | Compose | Dosen + tambahan tim | Autentikasi OIDC. App memvalidasi JWT dan menegakkan role |
| Traefik | k3d (bawaan k3s) | Platform | Ingress `capstone.localhost:8088` |
| Gitea + Runner | Compose | Dosen | Source, PR, CI (`.gitea/workflows/ci.yml`) |
| Registry | Compose | Dosen | Image immutable `:<git-sha-12>` |
| Argo CD | k3d, ns `argocd` | Dosen | Reconcile `capstone-gitops/overlays/dev`, self-heal, prune |
| Prometheus/Grafana | Compose (profile observability) | Dosen + dashboard tim | SLI/SLO, metrik bisnis |
| Trivy | Container di job CI | Dosen | Scan HIGH/CRITICAL (reporting gate `--exit-code 0`) |

### 2.4 Pemetaan role (Keycloak → aplikasi)

| Role aplikasi | Realm role Keycloak | User uji | Boleh | Ditolak (negative test) |
|---|---|---|---|---|
| Pengunjung | `user` (sudah ada) | `usera`, `userb` | lihat katalog, buat order, bayar, lihat tiket **miliknya** | lihat tiket user lain, ubah kuota, check-in |
| Petugas check-in | `operator` (sudah ada) | `operator` | `POST /api/checkin` | ubah kuota, lihat laporan penjualan |
| Panitia / EO | **`organizer` (tambahan)** | **`panitia` (tambahan)** | kelola TicketType/kuota, dashboard penjualan | check-in, kelola user |
| Admin sistem | `admin` (sudah ada) | `appadmin` | semua + konfigurasi | — |

> [!IMPORTANT]
> `--import-realm` hanya mengimpor saat realm **belum ada**. Tambahkan role `organizer` + user `panitia` lewat Admin Console (http://127.0.0.1:8081, admin/admin), lalu catat sebagai perubahan konfigurasi (ADR/evidence). Jangan mengedit `realm-capstone.json` lalu berharap otomatis ter-apply.

### 2.5 Alur kerja bisnis (runtime)

```mermaid
sequenceDiagram
  autonumber
  actor U as Pengunjung
  participant KC as Keycloak
  participant API as capstone-app
  participant DB as PostgreSQL
  participant PG as Payment Simulator/Gateway
  actor O as Petugas check-in

  U->>KC: Login (OIDC PKCE)
  KC-->>U: access token (realm_access.roles=user)
  U->>API: POST /api/orders {ticketTypeId, qty} + Bearer
  API->>DB: UPDATE ticket_type SET available=available-qty WHERE id=? AND available>=qty
  alt rows = 1
    API->>DB: INSERT order (PENDING_PAYMENT, expires_at=now()+15m)
    API-->>U: 201 orderCode + paymentUrl
  else rows = 0
    API-->>U: 409 SOLD_OUT
  end
  U->>PG: Bayar (redirect)
  PG->>API: POST /api/payments/notify (signature SHA-512)
  API->>DB: INSERT payment_notification ON CONFLICT DO NOTHING
  API->>DB: UPDATE orders SET status=PAID WHERE code=? AND status=PENDING_PAYMENT
  API->>DB: INSERT ticket x qty (token_hash unik), hanya jika transisi terjadi
  API-->>PG: 200 (callback duplikat juga 200, tanpa efek ganda)
  U->>API: GET /api/my/tickets (QR berisi token acak, bukan data sensitif)
  O->>API: POST /api/checkin {token} + Bearer(operator)
  API->>DB: UPDATE ticket SET status=USED WHERE token_hash=? AND status=VALID
  API-->>O: 200 VALID / 409 ALREADY_USED / 404
```

Scheduler `@Scheduled(every="60s")` mengembalikan kuota order yang kedaluwarsa (aman dijalankan di banyak replika karena memakai `UPDATE … WHERE status='PENDING_PAYMENT'`).

### 2.6 Alur delivery (CI/CD + GitOps)

```mermaid
flowchart LR
  DEV["git push main<br/>(capstone-app)"] --> CI1["Runner: mvn verify<br/>(unit + integrasi ke postgres:5432/capstone_test)"]
  CI1 --> CI2["docker build<br/>localhost:5001/student/capstone-app:SHA12"]
  CI2 --> CI3["Trivy HIGH/CRITICAL<br/>(report, exit 0)"]
  CI3 --> CI4["docker push"]
  CI4 --> CI5["commit newTag=SHA12<br/>ke capstone-gitops/overlays/dev"]
  CI5 --> ARGO["Argo CD detect revision"]
  ARGO --> K8S["Rolling update<br/>readiness /q/health/ready"]
```

---

## 3. Pemetaan Teknis Milestone

### Struktur repo yang disarankan

```text
student/capstone-app            (Gitea)               student/capstone-gitops (Gitea)
├── .gitea/workflows/ci.yml     (dari template)       ├── base/ (namespace, configmap, deployment,
├── .gitattributes              (* text=auto eol=lf)  │         service, ingress, ingress-metrics)
├── Dockerfile  (rename dari Dockerfile.example)      └── overlays/dev/kustomization.yaml
├── pom.xml, mvnw
├── src/main/java/id/a04/ticketing/
│   ├── event/  order/  payment/  ticket/  checkin/  report/  common/
├── src/main/resources/
│   ├── application.properties
│   ├── db/migration/V1__schema.sql, V2__seed.sql
│   └── META-INF/resources/ (index.html, checkin.html, dashboard.html, app.js)
└── src/test/java/... (ConcurrencyIT, PaymentIdempotencyIT, CheckinRaceIT, AuthorizationTest)

cloud-capstone-a04/             (portfolio, terpisah dari repo gitops)
├── 03-application-data/  03_evidence.jpg  EVIDENCE.md
├── 04-platform-kubernetes/  04_evidence.jpg  EVIDENCE.md
├── 05-ci-cd-gitops/  05_evidence.jpg  EVIDENCE.md
└── 07-observability-slo/  07_evidence.jpg  EVIDENCE.md  slo.md  dashboard.json
```

---

### 3.1 Milestone 03: Application & Data (rubrik 15%)

**Target gate M2:** *"Does the business process work before infrastructure complexity grows?"*

**A. Install / jalankan**
- Hanya `postgres` + `keycloak` dari compose (hemat RAM). Aplikasi jalan via `mvn quarkus:dev` di host.
- Buat database test: `docker exec capstone-postgres createdb -U capstone capstone_test`

**B. Generate proyek**
```powershell
mvn io.quarkus.platform:quarkus-maven-plugin:create -DprojectGroupId=id.a04 -DprojectArtifactId=capstone-app -DnoCode `
  -Dextensions="rest-jackson,hibernate-orm-panache,jdbc-postgresql,flyway,oidc,smallrye-health,micrometer-registry-prometheus,scheduler,hibernate-validator,smallrye-openapi,logging-json"
```

**C. `application.properties` (inti)**
```properties
quarkus.http.port=8080
quarkus.http.test-port=0                      # hindari bentrok dengan Keycloak di 8081
quarkus.datasource.db-kind=postgresql
quarkus.datasource.jdbc.url=${DB_URL:jdbc:postgresql://localhost:5432/capstone}
quarkus.datasource.username=${DB_USER:capstone}
quarkus.datasource.password=${DB_PASSWORD:capstone}
quarkus.datasource.devservices.enabled=false
quarkus.flyway.migrate-at-start=true
quarkus.hibernate-orm.database.generation=none

quarkus.oidc.auth-server-url=${OIDC_ISSUER:http://localhost:8081/realms/capstone}
quarkus.oidc.client-id=capstone-app
quarkus.oidc.application-type=service
# Token dari browser/curl ber-issuer localhost:8081, sedangkan pod menghubungi host.k3d.internal:8081
quarkus.oidc.token.issuer=${OIDC_TOKEN_ISSUER:http://localhost:8081/realms/capstone}
quarkus.oidc.devservices.enabled=false
quarkus.log.console.json=${LOG_JSON:false}

payment.provider=${PAYMENT_PROVIDER:simulator}
payment.server-key=${PAYMENT_SERVER_KEY:dev-only-key}
order.reservation-ttl=PT15M
order.max-qty=4

%test.quarkus.datasource.jdbc.url=jdbc:postgresql://${TEST_DB_HOST:localhost}:5432/capstone_test
%test.quarkus.oidc.tenant-enabled=false        # authz diuji dengan @TestSecurity
```

**D. Skema dan aturan konkurensi (`V1__schema.sql`)**
```sql
CREATE TABLE event (id BIGSERIAL PRIMARY KEY, name TEXT NOT NULL, venue TEXT, starts_at TIMESTAMPTZ, sales_open BOOLEAN DEFAULT false);
CREATE TABLE ticket_type (id BIGSERIAL PRIMARY KEY, event_id BIGINT REFERENCES event, name TEXT, price NUMERIC(12,2),
  quota INT NOT NULL, available INT NOT NULL CHECK (available >= 0 AND available <= quota));
CREATE TABLE app_user (id BIGSERIAL PRIMARY KEY, subject TEXT UNIQUE NOT NULL, username TEXT, email TEXT);
CREATE TABLE orders (id BIGSERIAL PRIMARY KEY, code TEXT UNIQUE NOT NULL, user_id BIGINT REFERENCES app_user,
  ticket_type_id BIGINT REFERENCES ticket_type, quantity INT CHECK (quantity BETWEEN 1 AND 4), amount NUMERIC(12,2),
  status TEXT NOT NULL, expires_at TIMESTAMPTZ NOT NULL, paid_at TIMESTAMPTZ, created_at TIMESTAMPTZ DEFAULT now());
CREATE TABLE payment (id BIGSERIAL PRIMARY KEY, order_id BIGINT UNIQUE REFERENCES orders, provider TEXT,
  provider_txn_id TEXT, amount NUMERIC(12,2), status TEXT, UNIQUE (provider, provider_txn_id));
CREATE TABLE payment_notification (id BIGSERIAL PRIMARY KEY, provider TEXT, notification_key TEXT, order_code TEXT,
  status TEXT, received_at TIMESTAMPTZ DEFAULT now(), UNIQUE (provider, notification_key));   -- riwayat callback (bukti QS-05)
CREATE TABLE ticket (id BIGSERIAL PRIMARY KEY, order_id BIGINT REFERENCES orders, seq INT, token_hash TEXT UNIQUE NOT NULL,
  status TEXT NOT NULL DEFAULT 'VALID', used_at TIMESTAMPTZ, used_by TEXT, UNIQUE (order_id, seq));  -- mustahil terbit ganda
```

| Operasi | SQL atomik | Quality scenario |
|---|---|---|
| Reservasi | `UPDATE ticket_type SET available = available - :q WHERE id=:id AND available >= :q` → rows=1 sukses | QS-02 |
| Callback | `INSERT payment_notification … ON CONFLICT DO NOTHING`, lalu `UPDATE orders SET status='PAID' WHERE code=:c AND status='PENDING_PAYMENT' AND expires_at > now()` → tiket diterbitkan **hanya** jika rows=1 | QS-05 |
| Bayar terlambat | Order `EXPIRED` + notifikasi PAID → status `LATE_PAYMENT_REVIEW` (keputusan bisnis yang harus kalian tulis) | — |
| Check-in | `UPDATE ticket SET status='USED', used_at=now(), used_by=:officer WHERE token_hash=:h AND status='VALID'` | QS-06 |
| Expiry | `UPDATE orders SET status='EXPIRED' WHERE status='PENDING_PAYMENT' AND expires_at<now() RETURNING …`, lalu kembalikan `available` | — |
| Token QR | 32 byte `SecureRandom` → base64url di QR, DB menyimpan `SHA-256(token)` | TB-2 |

**E. Endpoint dan otorisasi**

| Endpoint | Role |
|---|---|
| `GET /api/events`, `GET /api/ticket-types` | publik |
| `POST /api/orders`, `GET /api/my/orders`, `GET /api/my/tickets` | `user` (filter `subject = token.sub`) |
| `POST /api/payments/notify` | tanpa login, **wajib signature valid** |
| `POST /sim/pay/{orderCode}` | simulator (aktif hanya jika `payment.provider=simulator`) |
| `POST/PUT /api/admin/ticket-types` | `organizer`, `admin` |
| `GET /api/reports/sales` | `organizer`, `admin` |
| `POST /api/checkin` | `operator` |

**F. Bukti yang dikumpulkan → `03_evidence.jpg` + `EVIDENCE.md`**
1. Alur lengkap via UI/curl: order → bayar (simulator) → tiket → check-in.
2. Query DB sebelum/sesudah (`SELECT status, count(*) FROM orders GROUP BY 1`).
3. **QS-02**: 20 request paralel, kuota 1 → tepat 1× `201`, 19× `409`, `available=0`.
4. **QS-05**: callback identik 5× → 1 `payment`, 5 baris `payment_notification` (4 di-ignore), jumlah tiket = qty.
5. **QS-06**: 2 check-in paralel token sama → 1× `200`, 1× `409`.
6. Authz: `usera` → `POST /api/admin/ticket-types` = **403**; `panitia` = **201** *(juga dipakai di milestone 06)*.
7. Restart aplikasi → data tetap ada.

Contoh skrip QS-02 (PowerShell 7):
```powershell
$tok = (Invoke-RestMethod -Method Post http://localhost:8081/realms/capstone/protocol/openid-connect/token `
  -Body @{grant_type='password';client_id='capstone-app';username='usera';password='usera'}).access_token
1..20 | ForEach-Object -Parallel {
  try { Invoke-WebRequest -Method Post "$using:base/api/orders" -Headers @{Authorization="Bearer $using:tok"} `
        -ContentType 'application/json' -Body '{"ticketTypeId":1,"quantity":1}' | % StatusCode }
  catch { $_.Exception.Response.StatusCode.value__ } } -ThrottleLimit 20 | Group-Object | Select Name,Count
```

---

### 3.2 Milestone 04: Platform & Kubernetes (rubrik 15%)

**Target gate M3:** *"Can the workload be deployed repeatably and inspected?"*

**A. Install / jalankan:** `up-core.ps1`, `create-cluster.ps1`, `smoke-test.ps1` (bukti jalur registry → k3d).

**B. Dockerfile** (rename `Dockerfile.example`, tambah batas heap JVM):
```dockerfile
FROM eclipse-temurin:21-jre
WORKDIR /work
COPY target/quarkus-app/lib/ /work/lib/
COPY target/quarkus-app/*.jar /work/
COPY target/quarkus-app/app/ /work/app/
COPY target/quarkus-app/quarkus/ /work/quarkus/
EXPOSE 8080
USER 1001
ENV JAVA_OPTS_APPEND="-XX:MaxRAMPercentage=70"
ENTRYPOINT ["sh","-c","exec java $JAVA_OPTS_APPEND -jar /work/quarkus-run.jar"]
```

**C. Perubahan repo `capstone-gitops`**

| File | Perubahan |
|---|---|
| `base/configmap.yaml` | tambah `OIDC_TOKEN_ISSUER: http://localhost:8081/realms/capstone`, `PAYMENT_PROVIDER: simulator`, `LOG_JSON: "true"` |
| `base/deployment.yaml` | probe dipertahankan (`/q/health/ready`, `/q/health/live`). Tambah `startupProbe` (JVM cold start lambat di laptop): `failureThreshold: 30, periodSeconds: 3`. Requests/limits awal tetap 100m/192Mi → 500m/512Mi |
| `base/ingress-metrics.yaml` (baru) | lihat R3 di bagian 4. Supaya Prometheus bisa scrape |
| Secret (manual, **bukan di Git**) | `kubectl -n capstone create secret generic capstone-app-secret --from-literal=DB_PASSWORD=capstone --from-literal=PAYMENT_SERVER_KEY=<acak>` |

**D. Deploy pertama (manual, sebelum Argo CD; boleh karena dilakukan manusia, bukan CI)**
```powershell
mvn -B package -DskipTests
docker build -t localhost:5001/student/capstone-app:m04-manual .
docker push localhost:5001/student/capstone-app:m04-manual
kubectl apply -k .\capstone-gitops\overlays\dev   # setelah set newTag: m04-manual
kubectl -n capstone rollout status deploy/capstone-app
curl.exe -H "Host: capstone.localhost" http://127.0.0.1:8088/q/health/ready
```

**E. Uji yang dicatat**
- `kubectl get nodes -o wide`, `kubectl -n capstone get all,ingress`, `kubectl -n capstone describe deploy capstone-app` (probe + resources terlihat).
- Konektivitas DB dari pod (validasi R2): `kubectl run pgcheck -n capstone --rm -it --image=postgres:17-alpine --restart=Never -- pg_isready -h host.k3d.internal -p 5432`
- **Pod kill**: `kubectl -n capstone delete pod -l app=capstone-app` → ukur waktu hingga Ready lagi (target QS-03 ≤ 60 s) *(bisa dipakai di milestone 08)*.
- **Readiness**: hentikan Postgres sebentar → pod jadi `0/1 Ready`, Traefik berhenti mengirim trafik. Ini jawaban pertanyaan defense *"What does your readiness probe protect against?"*
- `kubectl top pod -n capstone` (metrics-server bawaan k3s) → baseline untuk FinOps *(milestone 09)*.

---

### 3.3 Milestone 05: CI/CD & GitOps (rubrik 10%)

**Target gate M4:** *"Can change move from source to runtime with traceability?"*

**A. Install / jalankan:** `bootstrap-gitea.ps1` → `start-runner.ps1` → `bootstrap-project.ps1` → `install-argocd.ps1` (butuh internet untuk manifest Argo CD dan `actions/checkout`).

**B. Ubah `ci.yml` (minimal, tanggung jawab pipeline tetap sama)**
```yaml
      - name: Verify application
        env:
          TEST_DB_HOST: postgres          # runner ada di capstone-net, jadi bisa resolve service compose
        run: |
          set -euo pipefail
          ./mvnw -B verify
```
dan tambahkan cache DB Trivy agar tidak download ulang tiap run:
```bash
docker run --rm -v /var/run/docker.sock:/var/run/docker.sock -v trivy-cache:/root/.cache/ \
  aquasec/trivy:${TRIVY_VERSION} image --severity HIGH,CRITICAL --exit-code 0 "$PUSH_IMAGE" | tee trivy.txt
```

**C. Argo CD**
- Application dari template (`repoURL: http://host.k3d.internal:3001/student/capstone-gitops.git`, `selfHeal: true`, `prune: true`). Argo CD akan **mengadopsi** resource dari deploy manual M04.
- Hemat RAM (catat sebagai ADR FinOps): `kubectl -n argocd scale deploy argocd-dex-server argocd-notifications-controller argocd-applicationset-controller --replicas=0` (kita tidak memakai SSO/notifikasi/ApplicationSet).
- UI: `./scripts/argocd-ui.ps1` → http://localhost:8082, password: `kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath="{.data.password}"` (decode base64, **jangan masukkan ke evidence**).

**D. Skenario bukti → `05_evidence.jpg`**
1. Gitea Actions run hijau (semua step) + log runner.
2. Tag immutable: `curl.exe http://127.0.0.1:5001/v2/student/capstone-app/tags/list` → tag = SHA-12 commit.
3. Output Trivy + **interpretasi 1 temuan prioritas tertinggi** *(dipakai ulang di milestone 06)*.
4. Commit `deploy: capstone-app <sha>` di repo gitops.
5. Argo CD `Synced/Healthy` di revision tersebut; `kubectl -n capstone get deploy capstone-app -o jsonpath="{..image}"` = SHA yang sama. **Traceability end-to-end.**
6. **Drift test**: `kubectl -n capstone scale deploy capstone-app --replicas=3`, lalu Argo mengembalikan ke 1. Catat waktunya.
7. **Rollback**: `git revert` commit deploy di repo gitops, lalu Argo rollout image sebelumnya.

---

### 3.4 Milestone 07: Observability & SLO (rubrik 10%)

**Target gate M5:** *"Can the team explain service health for a defined audience?"*

**A. Install / jalankan:** matikan runner (`docker stop capstone-gitea-runner`), lalu `up-observability.ps1`. Install k6: `scoop install k6` (atau container `grafana/k6`).

**B. Coding metrik bermakna (bukan dashboard default)**
- Histogram latensi dengan bucket SLO 2 detik:
```java
@Singleton
public class MetricsConfig {
  @Produces @Singleton
  MeterFilter httpSlo() {
    return new MeterFilter() {
      @Override public DistributionStatisticConfig configure(Meter.Id id, DistributionStatisticConfig c) {
        if (id.getName().startsWith("http.server.requests")) {
          return DistributionStatisticConfig.builder().percentilesHistogram(true)
            .serviceLevelObjectives(Duration.ofMillis(500).toNanos(), Duration.ofSeconds(2).toNanos())
            .build().merge(c);
        }
        return c;
      }
    };
  }
}
```
- Counter/gauge bisnis: `ticketing_orders_total{result=created|sold_out}`, `ticketing_payment_notifications_total{result=applied|duplicate|invalid_signature}`, `ticketing_checkin_total{result=valid|already_used|not_found}`, gauge `ticketing_ticket_available{type=…}`.

**C. Definisi SLI/SLO (`slo.md`)**

| SLI | PromQL | SLO (jendela uji) |
|---|---|---|
| Availability API | `sum(rate(http_server_requests_seconds_count{uri=~"/api/.*",outcome!="SERVER_ERROR"}[5m])) / sum(rate(http_server_requests_seconds_count{uri=~"/api/.*"}[5m]))` | ≥ 99% |
| Latency order | `histogram_quantile(0.95, sum by (le)(rate(http_server_requests_seconds_bucket{uri="/api/orders",method="POST"}[5m])))` | p95 ≤ 2 s pada 20 dan 50 VU |
| Latency (rasio) | `sum(rate(http_server_requests_seconds_bucket{uri="/api/orders",le="2.0"}[5m])) / sum(rate(http_server_requests_seconds_count{uri="/api/orders"}[5m]))` | ≥ 95% |
| Integritas bisnis | `sum(ticketing_payment_notifications_total{result="duplicate"})` vs jumlah tiket | 0 tiket ganda |

Error budget: 1% × total request di jendela uji (mis. 12.000 request → 120 error).

**D. Dashboard Grafana "Ticketing – Service Owner"**: (1) request rate per endpoint, (2) error ratio vs SLO line, (3) p95 latency vs garis 2 s, (4) sisa error budget, (5) tiket tersedia / terjual, (6) hasil check-in, (7) callback duplikat, (8) JVM heap + CPU pod. Export ke `dashboard.json`.

**E. Load test k6** (Host header agar lolos rule ingress):
```javascript
import http from 'k6/http'; import { check } from 'k6';
export const options = { stages: [{duration:'1m',target:20},{duration:'3m',target:50},{duration:'1m',target:0}] };
export default function () {
  const r = http.get('http://127.0.0.1:8088/api/ticket-types', { headers: { Host: 'capstone.localhost' } });
  check(r, { 'status 200': (x) => x.status === 200 });
}
```

**F. Bukti → `07_evidence.jpg`**: Prometheus target **UP**, dashboard saat load test, hasil SLO tercapai/tidak + interpretasi, sampel log JSON (`kubectl -n capstone logs deploy/capstone-app --tail=20`), dan satu insiden terkontrol (matikan Postgres 1 menit → error ratio naik dan error budget terpakai).

---

### 3.5 Template `EVIDENCE.md` (wajib di tiap folder)

```markdown
| Field | Isi |
|---|---|
| Scope | QS-02 pencegahan overselling, modul order |
| Owner | <nama> (dibuat), <nama> (review) |
| Source / version | capstone-app@<sha>, image :<sha>, PostgreSQL 17-alpine |
| Timestamp | 2026-11-xx 20:15 WIB |
| Method | 20 request paralel PowerShell 7, kuota=1 |
| Observation | 1×201, 19×409, available=0, 1 order PENDING_PAYMENT |
| Interpretation | Conditional UPDATE menyerialisasi alokasi di row lock PostgreSQL |
| Limitation | Diuji dari 1 laptop, 1 replika app; belum diuji dengan >1 node DB |
| Decision supported | ADR-002 (relational DB) dan tidak perlu distributed lock |
```

---

## 4. Analisis Risiko

| ID | Risiko | Dampak | Mitigasi |
|---|---|---|---|
| **R1** | **RAM 7,8 GB** = batas minimum guideline. Estimasi kasar: Keycloak ~0,6–0,8 GB, Argo CD ~0,6–0,9 GB, k3d (2 node + Traefik) ~0,8–1 GB, Quarkus ~0,3 GB/pod, build Maven di runner +1–1,5 GB, Prom+Grafana ~0,4 GB, Gitea+PG+registry ~0,4 GB, plus Windows ~2,5 GB | OOM, Docker Desktop hang, pod `CrashLoopBackOff`, hasil load test tidak valid | (1) **Staging per milestone** (tabel di bawah). (2) `.wslconfig`: `memory=5GB`, `swap=6GB`. (3) Trim Argo CD (3.3C). (4) `docker update --memory 1g --memory-swap 1500m capstone-keycloak`. (5) Pakai laptop anggota tim yang 16 GB sebagai **mesin integrasi & demo** |
| **R2** | Pod mengakses Postgres/Keycloak via `host.k3d.internal`, sedangkan port compose di-bind ke `127.0.0.1` | Kalau gateway Docker tidak meneruskan ke loopback host, app tidak bisa konek DB | Validasi **hari pertama** dengan `pg_isready` dari pod (3.2E). Kalau gagal: catat evidence-nya, lalu fallback ke alamat yang terbukti jalan dan dokumentasikan sebagai perubahan konfigurasi |
| **R3** | Prometheus scrape `host.docker.internal:8088/q/metrics` **tanpa Host header**, sementara ingress hanya punya rule `host: capstone.localhost` | Target Prometheus **DOWN (404)** | Tambah `base/ingress-metrics.yaml` di repo gitops: Ingress **tanpa host** dengan path `/q/metrics` (Prefix) → service `capstone-app:80`. Catat limitation: endpoint metrics tidak boleh publik di produksi |
| **R4** | Scrape lewat load balancer: dengan replika > 1, setiap scrape mengenai pod acak | `rate()` kacau (counter "reset" bolak-balik) | Saat jendela pengukuran SLO pakai `replicas: 1` dan nyatakan sebagai limitation. Opsi pengembangan: Prometheus agent di dalam cluster dengan `kubernetes_sd` |
| **R5** | Mismatch issuer OIDC (`localhost:8081` vs `host.k3d.internal:8081`) | Semua request ber-token **401** | `quarkus.oidc.token.issuer` diset eksplisit (3.1C) + `OIDC_TOKEN_ISSUER` di ConfigMap |
| **R6** | Test di CI: Testcontainers/DevServices di runner (Docker socket) tidak bisa diakses lewat `localhost` | `mvn verify` gagal di CI tapi lolos di laptop | DevServices off, test pakai `postgres:5432/capstone_test` via `TEST_DB_HOST`, authz test pakai `@TestSecurity` |
| **R7** | k3d `-p 8088:80@loadbalancer` dan `--api-port 6550` di-bind ke **semua interface** (bukan 127.0.0.1) | Melanggar semangat "localhost-only" saat di Wi-Fi kampus | Pastikan Windows Firewall memblokir inbound 8088/8443/6550 di profil Public, atau buat ulang cluster dengan `127.0.0.1:8088:80@loadbalancer` (catat sebagai perubahan script) |
| **R8** | `scripts/restore-postgres-validation.ps1`: `param()` diletakkan **setelah** dot-source, dan `ProcessStartInfo.ArgumentList` tidak ada di Windows PowerShell 5.1 | Script backup/restore gagal (milestone 08) | Install **PowerShell 7** (`winget install Microsoft.PowerShell`) dan jalankan via `pwsh`. Untuk restore, pindahkan baris `param(...)` ke paling atas (salinan tim) dan catat sebagai bugfix |
| **R9** | Docker socket di runner = akses privileged ke host | Kode berbahaya di repo bisa mengendalikan Docker host | Hanya repo tim sendiri, tidak menerima PR dari luar, dan diakui di threat model (milestone 06) |
| **R10** | Bottleneck konkurensi: semua order memperebutkan **satu baris** `ticket_type` | Lock contention saat flash sale, p95 naik | Transaksi sependek mungkin (UPDATE dulu, lalu INSERT order, lalu commit). Pool `quarkus.datasource.jdbc.max-size=16`. Jelaskan di defense sebagai trade-off konsistensi vs throughput (opsi masa depan: token bucket/queue) |
| **R11** | Callback palsu ke `/api/payments/notify` | Tiket terbit tanpa bayar | Verifikasi signature SHA-512 (`order_id+status_code+gross_amount+server_key`), cek nominal = `orders.amount`, server key hanya di Secret. Negative test: signature salah → 403 |
| **R12** | Secret/token bocor di screenshot/evidence/Git | Melanggar critical quality gate | `.gitignore` untuk `.env`, `infrastructure/.runtime/`, `backups/`. Redaksi token di semua screenshot. Jalankan `git grep -i password` sebelum submit |
| **R13** | Trivy & `actions/checkout` butuh internet; DB Trivy ±60 MB tiap run | CI lambat/gagal saat offline | Volume `trivy-cache`. Jalankan CI pertama saat ada internet |
| **R14** | Line ending CRLF dari Windows | Script bash di CI rusak | `.gitattributes` `* text=auto eol=lf` |

**Staging RAM per milestone**

| Milestone | Nyalakan | Matikan |
|---|---|---|
| 03 (coding) | postgres, keycloak, `quarkus:dev` | gitea, registry, k3d (`k3d cluster stop capstone`) |
| 04 | + registry, k3d | runner, observability |
| 05 | + gitea, runner, argocd (trim) | observability, quarkus:dev |
| 07 | + prometheus, grafana, k6 | runner (`docker stop capstone-gitea-runner`) |

---

## 5. Next Action: Hari Ini (±4 jam, mulai malam ini)

> [!IMPORTANT]
> Jalankan di **PowerShell 7** pada laptopmu (bukan di sandbox agent). Path pendek tanpa spasi lebih aman: `C:\cloud-capstone`.

**Langkah 0: Persiapan host (15 menit)**
```powershell
winget install Microsoft.PowerShell          # lalu buka "pwsh"
scoop install k6
# %USERPROFILE%\.wslconfig  → isi:
# [wsl2]
# memory=5GB
# swap=6GB
# processors=6
wsl --shutdown        # lalu jalankan ulang Docker Desktop
```

**Langkah 1: Ekstrak dan jalankan doctor (10 menit)**
```powershell
Expand-Archive .\Cloud_Computing_Common_Capstone_Infrastructure_Package.zip C:\cloud-capstone
cd C:\cloud-capstone\Cloud_Computing_Common_Capstone_Infrastructure_Package
Copy-Item infrastructure\.env.example infrastructure\.env
.\scripts\doctor.ps1                           # harus "READY"; simpan output → evidence/versions.txt
```

**Langkah 2: Core services (10 menit)**
```powershell
.\scripts\up-core.ps1
curl.exe http://127.0.0.1:3001/api/healthz
curl.exe http://127.0.0.1:8081/realms/capstone/.well-known/openid-configuration
curl.exe http://127.0.0.1:5001/v2/
docker update --memory 1g --memory-swap 1500m capstone-keycloak
```

**Langkah 3: Gitea, cluster, dan smoke test (30 menit)**
```powershell
.\scripts\bootstrap-gitea.ps1
.\scripts\create-cluster.ps1
kubectl get nodes -o wide
.\scripts\smoke-test.ps1                       # screenshot → kandidat bukti 04
kubectl run pgcheck -n default --rm -it --image=postgres:17-alpine --restart=Never -- pg_isready -h host.k3d.internal -p 5432   # validasi R2
.\scripts\bootstrap-project.ps1                # membuat student/capstone-app & student/capstone-gitops
```

**Langkah 4: Keycloak (15 menit)**
1. http://127.0.0.1:8081 → login `admin/admin` → realm **capstone**.
2. Realm roles → **Create** `organizer`. Users → **Create** `panitia` → set password `panitia` (non-temporary) → Role mapping: `organizer`.
3. Uji token:
```powershell
Invoke-RestMethod -Method Post http://localhost:8081/realms/capstone/protocol/openid-connect/token `
  -Body @{grant_type='password';client_id='capstone-app';username='panitia';password='panitia'} | % access_token
```

**Langkah 5: Skeleton aplikasi (90 menit)**
```powershell
cd C:\cloud-capstone
git clone http://127.0.0.1:3001/student/capstone-app.git
mvn io.quarkus.platform:quarkus-maven-plugin:create -DprojectGroupId=id.a04 -DprojectArtifactId=app-skeleton -DnoCode `
  -Dextensions="rest-jackson,hibernate-orm-panache,jdbc-postgresql,flyway,oidc,smallrye-health,micrometer-registry-prometheus,scheduler,hibernate-validator,smallrye-openapi,logging-json"
Copy-Item -Recurse -Force .\app-skeleton\* .\capstone-app\
Copy-Item .\app-skeleton\.mvn .\capstone-app\ -Recurse -Force
cd capstone-app
Rename-Item Dockerfile.example Dockerfile
"* text=auto eol=lf" | Set-Content .gitattributes
docker exec capstone-postgres createdb -U capstone capstone_test
```
Lalu isi `application.properties` (3.1C) dan `V1__schema.sql` (3.1D), buat endpoint `GET /api/events` + `GET /api/ticket-types`, lalu:
```powershell
.\mvnw.cmd quarkus:dev
curl.exe http://localhost:8080/q/health/ready
curl.exe http://localhost:8080/api/ticket-types
git add . ; git commit -m "feat: quarkus skeleton, schema v1, catalog API" ; git push
```

**Langkah 6: Dokumen keputusan (30 menit, bisa paralel oleh anggota lain)**
- Tulis aturan bisnis final: TTL reservasi **15 menit**, maks **4 tiket/order**, kebijakan **late payment → `LATE_PAYMENT_REVIEW`**.
- Draft **ADR-008** (Payment Simulator + adapter) dan **ADR-009** (UI+API 1 image).
- Kirim pesan ke dosen: minta persetujuan **single-tenant (Option B)** dan **payment simulator**, lampirkan ringkasan future tenant design.
- Buat folder portfolio `cloud-capstone-a04/` dengan 4 subfolder milestone + `EVIDENCE.md` kosong.

**Langkah 7: Matikan dengan aman sebelum tidur**
```powershell
docker compose --env-file infrastructure\.env -f infrastructure\docker-compose.yml --profile ci --profile observability stop
k3d cluster stop capstone
```

### Urutan hari berikutnya (perkiraan)

| Hari | Fokus | Output |
|---|---|---|
| D+1 – D+3 | Milestone 03: order, payment simulator, tiket, check-in, authz, QS-02/05/06 | `03_evidence.jpg` + `EVIDENCE.md` |
| D+4 | Milestone 04: image, deploy manual, probe, pod kill, `kubectl top` | `04_evidence.jpg` |
| D+5 – D+6 | Milestone 05: runner, CI hijau, Trivy, Argo CD, drift + rollback | `05_evidence.jpg` |
| D+7 – D+8 | Milestone 07: metrik, ingress-metrics, dashboard, k6, SLO | `07_evidence.jpg` + `slo.md` |
