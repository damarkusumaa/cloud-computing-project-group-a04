# End-to-End Live Demonstration Script (13-Step Scenario) — Kelompok A04
**Sistem Ticketing Bela Negara Festival**

## 0. Persiapan Sebelum Demo
- Jalankan `.\demo\prep.ps1` (pastikan `capstone-app` berstatus `1/1 Running`)
- Jalankan `.\demo\fill-grafana.ps1` (pastikan Prometheus `up` dan Grafana terisi)
- Siapkan tab browser:
  1. Web UI: `http://capstone.localhost:8088/`
  2. Swagger UI: `http://capstone.localhost:8088/q/swagger-ui/`
  3. Keycloak: `http://127.0.0.1:8081` (`admin`/`admin`, realm `capstone`)
  4. Gitea: `http://127.0.0.1:3001/student/capstone-app` (`student`/`student`)
  5. Prometheus: `http://127.0.0.1:9090/targets`
  6. Grafana: `http://127.0.0.1:3000/d/a04-ticketing-slo` (`admin`/`admin`)

---

## Skenario 1 — Masalah Bisnis & Alasan Cloud (M0 / M1)
- Jelaskan konteks **Ticketing Bela Negara Festival** dan 3 risiko utama: lonjakan trafik / **overselling**, **notifikasi pembayaran duplikat**, dan **penggunaan ulang QR code**.
- Jelaskan alasan arsitektur **Modular Monolith (Quarkus + PostgreSQL 17)**, single-tenant Option B (+ desain migrasi RLS), dan substrat provider-neutral `k3d/k3s` → CloudStack.

## Skenario 2 — Login User & Transaksi Bisnis End-to-End (M2)
- Jalankan `.\demo\create-order.ps1` **atau** demo langsung di **Web UI (`http://capstone.localhost:8088/`)**:
  1. Login `usera` (Keycloak role `user`) → `POST /api/orders` (kuota berkurang atomik, status `201`).
  2. Simulasi bayar lunas 2x (`POST /sim/pay/{orderCode}`) → klik #1 `PAID`, klik #2 `idempotentDuplicate: true` (tiket tidak ganda).
  3. Ambil QR (`GET /api/my/tickets`) → ganti token `operator` → `POST /api/checkin` 2x: scan #1 `200 CHECKIN_VALID`, scan #2 `409 TICKET_ALREADY_USED`.
  4. Ganti token `panitia` (role `organizer`) → `GET /api/reports/sales` (`200 OK`).

## Skenario 3 — Bukti Data Persisten di PostgreSQL (M2)
- Jalankan `.\demo\m2-app-data.ps1` → tunjukkan kuota berkurang akurat, pesanan `PAID`, dan tiket berstatus `USED`/`VALID` tersimpan permanen di PostgreSQL 17.

## Skenario 4 — Workload Kubernetes, Service Endpoint, & Swagger UI (M3)
- Jalankan `.\demo\m3-kubernetes.ps1` → tunjukkan 2 node `Ready`, `Deployment` `1/1 Running`, `Service`, **Traefik Ingress**, `ConfigMap`, `Secret`, dan `/q/health/ready` = `UP`.
- Buka **Swagger UI (`http://capstone.localhost:8088/q/swagger-ui/`)** → tunjukkan seluruh kontrak REST API terdokumentasi dan dapat diuji langsung.

## Skenario 5 — Automated CI Run & Immutable Artifact (M4)
- Buka **Gitea (`http://127.0.0.1:3001/student/capstone-app/actions`)** → tunjukkan pipeline `build-test-scan-publish` (`mvn verify` → `docker build` → `Trivy` → `docker push` → update repo `capstone-gitops`).
- Tunjukkan daftar tag immutable di Local Registry (`curl.exe http://127.0.0.1:5001/v2/student/capstone-app/tags/list`).

## Skenario 6 — Controlled GitOps State & Rollout Result (M4)
- Jalankan `.\demo\m4-cicd-gitops.ps1` → tunjukkan **Argo CD** berstatus **`Synced`** dan image aktif di Deployment Kubernetes cocok 100% dengan tag di repo GitOps (CI tidak pernah menjalankan `kubectl apply`).

## Skenario 7 — Demonstrasi Aksi Ditolak / Unauthorized Action (M6)
- Di **Web UI** (pakai token `usera`) klik **"Validasi Check-in"** atau **"Ringkasan Penjualan"** → ditolak **`HTTP 403 Forbidden`**.
- Tunjukkan `.\demo\m6-security.ps1` (tidak ada secret asli di Git, semua port `127.0.0.1`) dan bukti tabel `evidence/06-security/` (tanpa token `401`, role salah `403`, signature webhook palsu `403 INVALID_SIGNATURE`).

## Skenario 8 — Security Scan (Trivy) & Temuan Prioritas Tertinggi (M6)
- Tunjukkan bukti Trivy (`v0.76.0`) pada `evidence/06-security/EVIDENCE.md`:
  - **Prioritas tertinggi**: dependensi Java yang terekspos jaringan (mitigasi: upgrade BOM Quarkus).
  - **Prioritas sedang**: paket OS pada base image `eclipse-temurin:21-jre` (mitigasi: non-root `USER 1001`, resource limit, roadmap migrasi ke minimal base image, dan menaikkan gate CI dari `--exit-code 0` ke `--exit-code 1 --ignore-unfixed`).

## Skenario 9 — Health, Metrics, Dashboard, & SLI/SLO (M5)
- Jalankan `.\demo\m5-observability-slo.ps1` → buka **Prometheus (`:9090/targets`)** (`UP`) dan **Grafana (`:3000/d/a04-ticketing-slo`)**.
- Jelaskan 1 target SLO utama: **Availability ≥ 99%** (aktual **100%**) dan **Latency p95 ≤ 2.000 ms** (aktual uji 100 request **175,04 ms**), serta metrik bisnis kustom (`pay: applied` vs `pay: duplicate`, `qr: valid` vs `qr: already_used`, JVM Heap ~21–28 MB / 360 MB).

## Skenario 10 — Controlled Failure & Recovery / Reconciliation (M7)
- Jalankan `kubectl -n capstone delete pod -l app=capstone-app` → tunjukkan ReplicaSet otomatis membuat pod pengganti tanpa kehilangan data di PostgreSQL (tercatat di M04/M08: pulih dalam ~33 detik pada delay default; nyatakan jujur ini *self-healing orchestration*, bukan HA multi-node).

## Skenario 11 — Backup & Actual Restore Proof (M7)
- Jalankan `.\demo\m7-reliability-recovery.ps1` → tunjukkan artefak `backups/capstone-*.dump` **dan** bukti *actual restore* ke database terpisah **`capstone_restore_validation`** (8 tabel & data bisnis cocok 100% dalam < 3 detik, memenuhi target **RTO ≤ 15 menit**; RPO jujur sesuai jadwal `pg_dump` ≤ 60 menit).

## Skenario 12 — Resource, Capacity, & FinOps Assumptions (M8)
- Jalankan `.\demo\m8-capacity-finops.ps1` → tunjukkan `kubectl top nodes`, `kubectl -n capstone top pods` (~105m CPU / ~184Mi RAM vs `requests 100m/192Mi`, `limits 500m/512Mi` → dapat di-*rightsize* ke `384Mi`), efisiensi RAM 8 GB, serta estimasi **Unit Cost CloudStack 10 hari = Rp 30 / tiket** (Rp 150.000 / 5.000 tiket).

## Skenario 13 — Architecture Decisions, 2 Residual Risks, & Improvement Roadmap (ADR)
- Jalankan `.\demo\adr.ps1` → tampilkan 9 ADR (`ADR-001`–`ADR-009`).
- Sebutkan **2 risiko residual**: (1) Single-host & single-DB SPOF pada laptop lokal `k3d`, (2) RPO masih berbasis snapshot periodik & *cold-start* OIDC pertama.
- Sebutkan **Roadmap terprioritas**: (1) Migrasi ke multi-VM **Apache CloudStack IaaS**, (2) `replicas: 2` + HPA + *warmup*, (3) PostgreSQL WAL Archiving (PITR) ke Object Storage untuk RPO ≤ 5 menit, (4) Multi-Tenancy PostgreSQL RLS + Trivy blocking gate.
