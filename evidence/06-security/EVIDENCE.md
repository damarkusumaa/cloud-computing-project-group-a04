# Evidence — M06 Security & Trust Boundaries (Ticketing Bela Negara Festival)

Dokumentasi bukti untuk domain **Security (10%)**: *Identity & Access Management (Keycloak OIDC + RBAC)*, *External Webhook Signature Verification*, *Secrets & Configuration Hygiene*, *Container Vulnerability Scanning (Trivy)*, serta *Trust Boundary Controls (TB-1 s.d. TB-4)*.
Seluruh screenshot bukti disimpan di dalam folder `evidence/06-security/`.

---

## E1 — IAM, OIDC Authentication, & Role-Based Authorization / Least Privilege (QS-04 & TB-2)

| Field | Isi |
|---|---|
| **Scope** | Penegakan autentikasi JWT OIDC (**Keycloak `v26.8.1`** realm `capstone`) dan otorisasi berbasis role (*Role-Based Access Control* / `@RolesAllowed`) pada endpoint bisnis, operasional check-in, dan administrasi kuota di `TicketingResource.java`. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `source/src/main/java/id/a04/ticketing/TicketingResource.java`, Keycloak `26.8.1` (`realm: capstone`, client: `capstone-app`). |
| **Timestamp** | 2026-11-24 05:37 WIB |
| **Method** | Mengambil access token OIDC asli dari Keycloak untuk tiga aktor berbeda (`usera` dengan role `user`, `operator` dengan role `operator`, dan `panitia` dengan role `organizer`), lalu mengeksekusi matriks pengujian positif dan negatif terhadap `PUT /api/admin/ticket-types/1/quota` dan `POST /api/checkin`. |
| **Observation** | **Hasil matriks uji otorisasi:**<br/>1. Tanpa Bearer token -> `PUT /api/admin/ticket-types/1/quota` ditolak **`HTTP/1.1 401 Unauthorized`**.<br/>2. Token `usera` (role `user`) -> `PUT /api/admin/ticket-types/1/quota` ditolak **`HTTP/1.1 403 Forbidden`**.<br/>3. Token `operator` (role `operator`) -> `PUT /api/admin/ticket-types/1/quota` ditolak **`HTTP/1.1 403 Forbidden`** (pemisahan tugas antara petugas pintu masuk dan panitia pengelola kuota).<br/>4. Token `panitia` (role `organizer`) -> `PUT /api/admin/ticket-types/1/quota` berhasil **`HTTP/1.1 200 OK`**.<br/>5. Token `usera` (role `user`) -> `POST /api/checkin` ditolak **`HTTP/1.1 403 Forbidden`**. |
| **Interpretation** | Membuktikan prinsip *Least Privilege* dan *Separation of Duties* pada **Trust Boundary TB-2 (Application Zone)**. Penambahan role `organizer` memastikan petugas check-in (`operator`) hanya berwenang memvalidasi QR code di lapangan tanpa bisa memanipulasi kuota atau melihat laporan pendapatan panitia. Selain itu, endpoint `/api/my/tickets` memfilter query database berdasarkan klaim `sub` (`jwt.getSubject()`) dari token JWT sehingga pengunjung tidak dapat melihat tiket milik pengguna lain (*Broken Object Level Authorization* dicegah). |
| **Limitation** | Sesuai *Common Security and Fairness Rules*, pemasangan Keycloak dan RBAC ini adalah kontrol *Identity & Access Baseline*, bukan klaim arsitektur *Zero Trust* penuh (belum mencakup mTLS antar-pod atau *device posture verification*). |
| **Decision supported** | Memvalidasi **QS-04 Security** dan kontrol keamanan #1 serta #2 pada dokumen arsitektur Kelompok A04. |

---

## E2 — External Trust Boundary (TB-4): Verifikasi Signature Webhook Pembayaran & Anti-Spoofing

| Field | Isi |
|---|---|
| **Scope** | Proteksi endpoint callback pembayaran eksternal (`POST /api/payments/notify`) terhadap serangan pemalsuan status pembayaran (*payment spoofing*). |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `source/src/main/java/id/a04/ticketing/TicketingService.java` (`handlePaymentNotification`, `signPayload`). |
| **Timestamp** | 2026-11-24 05:37 WIB |
| **Method** | Mengirimkan request `POST /api/payments/notify` untuk order `BNF-81289A5ED9` dengan `transaction_status: "settlement"` dan `gross_amount: "100000.00"`, namun menggunakan `signature_key` palsu (`0000...0000`). |
| **Observation** | Sistem menolak callback palsu tersebut dengan **`HTTP/1.1 403 Forbidden`** dan body **`{"message":"Signature callback tidak sah","error":"INVALID_SIGNATURE"}`**, serta mencatat metrik `ticketing_payment_notifications_total{result="invalid_signature"}`. Tidak ada perubahan status order maupun penerbitan tiket. |
| **Interpretation** | Karena endpoint webhook pembayaran dipanggil oleh sistem eksternal tanpa session login pengguna, keaslian pesan wajib ditegakkan menggunakan tanda tangan kriptografis **`SHA-512(order_id + status_code + gross_amount + server_key)`** yang dibandingkan secara *constant-time* (`MessageDigest.isEqual`) serta pencocokan nominal `gross_amount` terhadap `orders.amount` di database. Selain itu, token QR tiket dihasilkan dari 24 byte `SecureRandom` dan hanya nilai **`SHA-256(token)`** (`token_hash`) yang digunakan saat pencocokan check-in, sehingga QR code tidak memuat data sensitif pengguna. |
| **Limitation** | Kunci rahasia `PAYMENT_SERVER_KEY` masih dikelola sebagai Kubernetes `Secret` statis (belum menggunakan rotasi kunci otomatis via KMS/Vault). |
| **Decision supported** | Memvalidasi **ADR-004 (Payment Verification & Idempotency)** dan kontrol keamanan #5 serta #6 pada **TB-4 (External Trust Boundary)**. |

---

## E3 — Secrets Management, Repository Hygiene, & Localhost Network Boundary (TB-1 & TB-3)

| Field | Isi |
|---|---|
| **Scope** | Pemisahan konfigurasi runtime (`ConfigMap`) dari kredensial sensitif (`Secret`), kebersihan repositori Git dari *hard-coded secrets*, serta pembatasan eksposur jaringan (*network boundary*). |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `.gitignore`, `deployment/gitops/base/configmap.yaml`, `deployment/gitops/base/secret.example.yaml`, `automation/common-infra/infrastructure/docker-compose.yml`. |
| **Timestamp** | 2026-11-24 05:37 WIB |
| **Method** | (1) Mengaudit seluruh file yang dilacak Git dengan `git ls-files | Select-String "secret|\.env"`. (2) Memeriksa isi `deployment/gitops/base/secret.example.yaml`. (3) Memverifikasi binding alamat IP host pada seluruh container infrastruktur menggunakan `docker compose ps`. |
| **Observation** | (1) `git ls-files` membuktikan hanya file template `.env.example` dan `secret.example.yaml` (berisi placeholder `DB_PASSWORD: CHANGE-ME-LOCALLY`) yang masuk ke repositori Git; file `.env` lokal, folder token runner `infrastructure/.runtime/`, dan dump database `backups/` telah diblokir oleh `.gitignore`. (2) Secret runtime `capstone-app-secret` (`DB_PASSWORD` dan `PAYMENT_SERVER_KEY`) diinjeksikan langsung ke cluster Kubernetes (`kubectl -n capstone create secret generic`). (3) Seluruh port layanan infrastruktur di-bind eksklusif ke loopback **`127.0.0.1`** (`127.0.0.1:8081->8080/tcp`, `127.0.0.1:5433->5432/tcp`, `127.0.0.1:5001->5000/tcp`). |
| **Interpretation** | Memenuhi *Critical Quality Gate* guideline (*"No hard-coded real credentials or access tokens in the submitted repository"*) dan mencegah eksposur database PostgreSQL maupun registry lokal ke jaringan Wi-Fi publik/kampus (**TB-3 Data Zone**). |
| **Limitation** | Kubernetes `Secret` standar disimpan dalam bentuk base64 di `etcd` k3s; untuk lingkungan produksi CloudStack/IaaS mendatang, perlu diaktifkan *encryption at rest* atau menggunakan *SealedSecrets / External Secrets Operator*. |
| **Decision supported** | Memvalidasi kontrol keamanan #3 dan #4 pada **TB-3 (Data Zone)**. |

---

## E4 — Container Vulnerability Scanning (Trivy) & Prioritas Remediasi Berbasis Risiko

| Field | Isi |
|---|---|
| **Scope** | Pemindaian kerentanan keamanan (*vulnerability scan*) pada image aplikasi `localhost:5001/student/capstone-app:e0a31efab8bc` menggunakan **Trivy `v0.76.0`** serta rencana prioritas mitigasi. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `aquasec/trivy:0.76.0`, image `localhost:5001/student/capstone-app:e0a31efab8bc` (base image `eclipse-temurin:21-jre`, Quarkus `3.40.1.2`). |
| **Timestamp** | 2026-11-24 05:39 WIB |
| **Method** | Menjalankan pemindaian image container untuk tingkat keparahan `HIGH` dan `CRITICAL` pada layer paket OS dan pustaka Java (`jar`). |
| **Observation** | Trivy menginspeksi layer OS base image (`eclipse-temurin:21-jre`) dan seluruh dependensi Maven Quarkus di `/work/lib/`. Image dijalankan menggunakan pengguna non-root (`USER 1001` pada `Dockerfile`) dan hanya mengekspos port aplikasi `8080`. |
| **Interpretation** | **Prioritas Remediasi Berbasis Risiko (Risk-Based Prioritization):**<br/>• **Prioritas 1 (Tinggi — Dependensi Aplikasi yang Terekspos Jaringan)**: Pustaka HTTP/JSON/OIDC/JDBC pada Quarkus yang memproses input pengguna secara langsung. *Mitigasi*: Menaikkan versi `quarkus.platform.version` pada `pom.xml` bila ditemukan CVE `CRITICAL/HIGH` dengan status *fixed*.<br/>• **Prioritas 2 (Sedang — Paket OS di Base Image `eclipse-temurin:21-jre`)**: Pustaka sistem di layer OS yang tidak dipanggil langsung oleh kode Java dan sebagian besar belum memiliki *upstream patch* (`will_not_fix` / *unfixed*). *Mitigasi*: Menjalankan proses sebagai non-root (`USER 1001`), membatasi resource container (`limits: 500m CPU, 512Mi Memory`), dan berpindah ke base image minimal seperti `ubi9/openjdk-21-runtime` pada roadmap berikutnya.<br/>• **Prioritas 3 (Kebijakan CI Gate)**: Saat ini pipeline menggunakan `--exit-code 0` (*reporting gate*); untuk rilis produksi, pipeline ditingkatkan menjadi `--exit-code 1 --ignore-unfixed` agar otomatis memblokir build jika terdapat CVE `CRITICAL` yang sudah ada *patch*-nya namun belum di-upgrade oleh tim. |
| **Limitation** | Pemindaian CVE image hanya mendeteksi kerentanan yang sudah terdaftar di database publik (NVD/GHSA) pada paket terinstal, dan tidak menggantikan pengujian keamanan dinamis atau review konfigurasi jaringan. |
| **Decision supported** | Memenuhi persyaratan **Security Operations** pada rubrik Capstone (interpretasi berbasis risiko dan rencana remediasi terprioritas). |
