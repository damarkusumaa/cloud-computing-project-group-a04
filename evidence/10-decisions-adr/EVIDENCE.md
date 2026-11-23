# Evidence — M10 Architecture Decision Records / ADRs (Ticketing Bela Negara Festival)

Dokumentasi bukti untuk folder **`10-decisions-adr/`** (*Architecture & Quality Attributes — 15%*).
Gambar bukti ringkasan 9 keputusan arsitektur disimpan pada [`10_evidence.jpg`](./10_evidence.jpg), dan dokumen rincian lengkap setiap ADR tersimpan di [`../../decisions/ADR-001-to-009.md`](../../decisions/ADR-001-to-009.md).

---

## E1 — Katalog Architecture Decision Records (ADR-001 s.d. ADR-009) & Traceability ke Bukti Pengujian

| Field | Isi |
|---|---|
| **Scope** | Sembilan keputusan arsitektur utama (**ADR-001 s.d. ADR-009**) yang mendasari desain, implementasi, keamanan, pengiriman GitOps, pemulihan, dan optimasi FinOps sistem Ticketing Bela Negara Festival. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `decisions/ADR-001-to-009.md`, Dokumen Proposal Kelompok A04 Bagian 2.5, branch `main`. |
| **Timestamp** | 2026-11-24 05:55 WIB |
| **Method** | Menyusun setiap keputusan arsitektur menggunakan format standar ADR (*Status, Konteks, Keputusan, Alternatif yang Dipertimbangkan, Konsekuensi/Trade-off, dan Bukti Pengujian Terkait*), lalu memverifikasi keterkaitan setiap ADR terhadap bukti nyata di Milestone 03 s.d. 09. |
| **Observation** | **Ringkasan 9 ADR Kelompok A04:**<br/>• **ADR-001 (Modular Monolith Quarkus Java 21)**: Menyatukan REST API + Web UI statis dalam 1 container (`~184Mi RAM`), menghindari overhead microservices.<br/>• **ADR-002 (PostgreSQL 17 + Atomic Conditional Update)**: Mencegah *overselling* (QS-02: 20 thread berebut 1 tiket -> 1 berhasil, 19 `409 SOLD_OUT`).<br/>• **ADR-003 (Provider-Neutral Architecture)**: Menggunakan abstraksi OCI, Kubernetes/Kustomize, OIDC, dan Prometheus yang siap dipetakan dari k3d lokal ke Apache CloudStack IaaS.<br/>• **ADR-004 (SHA-512 Payment Verification & Idempotency)**: Menolak callback palsu (`403 INVALID_SIGNATURE`) dan mencegah duplikasi tiket saat callback diulang 5x (QS-05).<br/>• **ADR-005 (Server-Side Atomic QR Check-in)**: Token QR 24-byte `SecureRandom` di-hash `SHA-256`; scan kedua pada QR yang sama ditolak `409 TICKET_ALREADY_USED` (QS-06).<br/>• **ADR-006 (Justified Single-Tenant Option B + Future RLS Design)**: Fokus MVP pada satu event (*Bela Negara Festival*) disertai rancangan migrasi multi-tenant menggunakan klaim grup Keycloak (`/tenant-a`, `/tenant-b`) dan *PostgreSQL Row-Level Security (RLS)*.<br/>• **ADR-007 (Kubernetes k3d/k3s & Pull-Based GitOps Argo CD)**: CI Gitea Runner membangun image immutable (`e0a31efab8bc`) tanpa menjalankan `kubectl apply`; Argo CD melakukan *reconcile* dan *drift self-healing*.<br/>• **ADR-008 (Local Midtrans-Compatible Payment Simulator)**: Mematuhi aturan *localhost-only boundary* (tanpa ngrok/tunnel publik) sambil tetap menguji verifikasi kriptografi webhook SHA-512.<br/>• **ADR-009 (8 GB RAM FinOps & Probe Tuning)**: Membatasi heap JVM (`-XX:MaxRAMPercentage=70`), mematikan 3 controller opsional Argo CD (hemat ~400 MiB RAM), dan menyesuaikan `livenessProbe` untuk stabilitas startup. |
| **Interpretation** | Membuktikan bahwa setiap komponen teknologi dan pola desain yang dipilih memiliki alasan bisnis/teknis yang kuat, alternatif yang dievaluasi secara jujur, kesadaran terhadap *trade-off*, serta bukti eksperimen nyata di dalam repositori. |
| **Limitation** | ADR-006 (migrasi multi-tenant RLS) dan ADR-003 (migrasi VM fisik ke Apache CloudStack) masih berupa rancangan tervalidasi yang dijadwalkan pada *Improvement Roadmap* berikutnya. |
| **Decision supported** | Memenuhi persyaratan **Deliverable B (Architecture Pack — ADRs)** dan domain penilaian **Architecture & Quality Attributes (15%)**. |
