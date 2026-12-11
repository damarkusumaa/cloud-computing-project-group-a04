# cloud-capstone-group-a04 - Sistem Ticketing Bela Negara Festival (BELFEST)

Proyek Capstone **Cloud Computing** - **Kelompok A04**  
Program Studi S1 Sistem Informasi, Fakultas Ilmu Komputer, Universitas Pembangunan Nasional "Veteran" Jakarta  
**Dosen Pengampu:** I Wayan Widi Pradnyana, S.Kom., MTI.

Sistem ticketing digital *end-to-end* untuk satu acara (**Bela Negara Festival**) yang mencakup katalog tiket, reservasi kuota atomik anti-*overselling*, verifikasi pembayaran *idempotent* (`SHA-512`), penerbitan tiket QR (`SHA-256`), validasi *check-in* sekali pakai, serta laporan penjualan - dijalankan, diamankan, dipantau, dan dipulihkan di atas **Common Capstone Infrastructure**.

| Informasi | Detail |
| :--- | :--- |
| **Case / Track** | Event Management - Ticketing Bela Negara Festival (BELFEST) |
| **Anggota Kelompok A04** | Nabiha Farha Fitriani Z. (`2310512042`), Alvita Dita Azzahra (`2410512004`), Muhammad Saddam M. (`2410512038`), Damar Kusumawardhani (`2410512069`) |
| **Stack Aplikasi** | Quarkus `3.40.1.2` (Java 21, Modular Monolith), PostgreSQL `17` + Flyway, Keycloak `26.8.1` (OIDC) |
| **Platform & DevSecOps** | Docker, k3d/k3s (`v1.35.5+k3s1`), Traefik, Gitea `28.2.0` + Runner `5.1.1`, Local OCI Registry, Trivy `0.76.0`, Argo CD, Prometheus `3.15.1`, Grafana `13.2.4` |
| **Tenancy** | Single-Tenant (Option B) - terdokumentasi pada [`decisions/ADR-001-to-009.md`](decisions/ADR-001-to-009.md) |

---

## Ringkasan Capaian Terverifikasi (M0-M8)

| Milestone | Fokus | Bukti Utama & Hasil Terukur | Folder Bukti |
| :---: | :--- | :--- | :--- |
| **M0-M1** | Problem, Arsitektur & ADR | Arsitektur *provider-neutral*, 4 Trust Boundaries (`TB-1`-`TB-4`), `ADR-001` s.d. `ADR-009` | [`evidence/`](evidence/) |
| **M2** | Application & Data | 4/4 JUnit lulus (20 thread -> 1 `201`, 19 `409`; 5x callback *idempotent*; QR konkuren; RBAC); DB persisten (`21` paid orders, `23` tiket) | [`evidence/03-application-data`](evidence/03-application-data/) |
| **M3** | Platform & Kubernetes | Klaster `k3d` 2 node, Pod `1/1 Running`, `/q/health/ready` `UP`, Swagger UI (`OAS 3.1`) aktif | [`evidence/04-platform-kubernetes`](evidence/04-platform-kubernetes/) |
| **M4** | CI/CD & GitOps | Gitea Actions Run #4 Success (`3m32s`), tag *immutable* (`m04-swagger`, `e0a31efab8bc`), Argo CD `Synced & Healthy`, *drift self-heal* `< 6 detik` | [`evidence/05-ci-cd-gitops`](evidence/05-ci-cd-gitops/) |
| **M5** | Observability & SLO | Prometheus `UP (1/1)`, 6 panel kustom Grafana, Availability `100%` (SLO `>= 99%`), `p95 = 175,04 ms` (SLO `<= 2s`) | [`evidence/07-observability-slo`](evidence/07-observability-slo/) |
| **M6** | Security & IAM | Keycloak 5 users (4 role), `401/403/200` valid, fake webhook ditolak `403`, bind `127.0.0.1`, non-root `USER 1001`, Trivy `0.76.0` | [`evidence/06-security`](evidence/06-security/) |
| **M7** | Reliability & Recovery | Pod recovery `33,05 detik` (`<= 60s`), `pg_restore` 8 tabel `< 3 detik` (`Rp 800.000` cocok 100%), `RTO < 1 menit`, RPO `<= 60 menit` | [`evidence/08-reliability-recovery`](evidence/08-reliability-recovery/) |
| **M8** | Capacity, FinOps & Roadmap | Tuning Argo CD `0/0` (hemat `~400 MB`), rightsizing `512Mi -> 384Mi`, model CloudStack 10 hari = **`Rp 30 / tiket`** (`0,06%`) | [`evidence/09-capacity-finops`](evidence/09-capacity-finops/) |

---

## Alur Repositori & GitOps

```mermaid
flowchart LR
  GH["GitHub Monorepo<br/>(sumber kebenaran & submission)"] -->|"automation/sync/push-to-gitea.ps1<br/>source/"| GA["Gitea: student/capstone-app<br/>(CI: verify, build, Trivy, push)"]
  GH -->|"deployment/gitops/"| GG["Gitea: student/capstone-gitops<br/>(Kustomize desired state)"]
  GA -->|"CI commit newTag"| GG
  GG -->|"pull & self-heal"| ARGO["Argo CD -> k3d cluster"]
  GG -.->|"pull-from-gitea.ps1"| GH
```

- **GitHub** digunakan untuk kolaborasi tim, dokumentasi, arsip `evidence/`, dan final submission.
- **Gitea lokal** menjalankan CI/CD resmi sesuai infrastruktur dosen. Pipeline CI **tidak** menjalankan `kubectl apply`; seluruh sinkronisasi klaster dikelola secara *pull-based* oleh **Argo CD**.

---

## Struktur Repositori

```text
cloud-capstone-group-a04/
|-- final-report.pdf            # Laporan Akhir Kelompok A04
|-- README.md                   # Ringkasan proyek, endpoint, dan skrip demo
|-- CONTRIBUTING.md             # Alur kerja harian & aturan PR
|-- source/                     # Aplikasi Quarkus (Java 21), Dockerfile, & .gitea/workflows/ci.yml
|-- deployment/gitops/          # Manifest Kustomize (base/ dan overlays/dev/)
|-- automation/
|   |-- common-infra/           # Paket infrastruktur dosen (Docker Compose & skrip setup)
|   `-- sync/                   # Skrip sinkronisasi GitHub <-> Gitea lokal
|-- architecture/               # Diagram arsitektur, data flow, workflow, & ERD
|-- decisions/                  # Architecture Decision Records (ADR-001 s.d. ADR-009)
|-- demo/                       # Skrip demo otomatis per milestone & DEMO_SCRIPT.md
|-- evidence/                   # Bukti terverifikasi (01 s.d. 11, standar 9 field)
|-- individual-reflections/     # Refleksi individu tiap anggota tim
`-- docs/                       # Dokumen referensi & rencana capstone
```

---

## Endpoint Layanan Lokal

| Layanan | URL Lokal | Keterangan |
| :--- | :--- | :--- |
| **Web UI BELFEST** | `http://capstone.localhost:8088/` | Katalog, pemesanan, simulasi bayar, tiket QR, check-in |
| **Swagger UI (OAS 3.1)** | `http://capstone.localhost:8088/q/swagger-ui/` | Dokumentasi & uji interaktif REST API |
| **Health Check** | `http://capstone.localhost:8088/q/health/ready` | Status aplikasi & konektivitas JDBC PostgreSQL |
| **Gitea (CI/GitOps)** | `http://127.0.0.1:3001/` | Repo `student/capstone-app`, `student/capstone-gitops`, & Gitea Actions |
| **Keycloak (OIDC)** | `http://127.0.0.1:8081/` | Realm `capstone` (`usera`, `userb`, `panitia`, `operator`, `appadmin`) |
| **Prometheus** | `http://127.0.0.1:9090/targets` | Scraping `/q/metrics` tiap 10 detik (`UP 1/1`) |
| **Grafana Dashboard** | `http://127.0.0.1:3000/d/a04-ticketing-slo` | 6 panel *Service-Owner* (SLO Availability, Latency, Orders, Payment, QR, JVM) |

---

## Skrip Demo Cepat (Windows PowerShell)

Jalankan dari root folder repository (`D:\cloud-capstone-group-a04`):

| Perintah | Fungsi |
| :--- | :--- |
| `.\demo\prep.ps1` | Menyalakan layanan inti Docker Compose, klaster `k3d`, restart CoreDNS, dan cek status pod |
| `.\demo\fill-grafana.ps1` | Menyalakan Prometheus/Grafana dan memastikan target scraping `UP` |
| `.\demo\create-order.ps1` | Simulasi end-to-end order, bayar, dan penerbitan tiket lewat API |
| `.\demo\m2-app-data.ps1` | Cek persistensi kuota, pesanan `PAID`, dan tiket pada PostgreSQL 17 |
| `.\demo\m3-kubernetes.ps1` | Cek node `k3d`, Pod, Service, Ingress, ConfigMap, Secret, dan `/q/health/ready` |
| `.\demo\m4-cicd-gitops.ps1` | Cek katalog tag *immutable* Local Registry, status Argo CD, dan image aktif |
| `.\demo\m5-observability-slo.ps1` | Cek status target scraping Prometheus (`capstone-app` & `prometheus`) |
| `.\demo\m6-security.ps1` | Audit file `.example` di Git dan pembatasan port `127.0.0.1` |
| `.\demo\m7-reliability-recovery.ps1` | Verifikasi 8 tabel & agregat bisnis hasil `pg_restore` serta daftar file `.dump` |
| `.\demo\m8-capacity-finops.ps1` | Cek `kubectl top nodes`, `kubectl top pods`, dan konfigurasi `requests/limits` |

Panduan demo 13 langkah lengkap tersedia pada [`demo/DEMO_SCRIPT.md`](demo/DEMO_SCRIPT.md).

---

## Batasan Jujur & Aturan Keamanan

- **Batasan Praktikum:** Berjalan pada satu host lokal (`7,8 GB RAM`) dengan `1` replika aplikasi (*belum High Availability penuh*), menggunakan *Payment Simulator* internal (kompatibel `SHA-512` Midtrans), check-in *online-only*, serta RPO berbasis `pg_dump` periodik (`<= 60 menit`; target `<= 5 menit` masuk roadmap WAL Archiving/PITR).
- **Keamanan Repository:** Jangan pernah melakukan commit terhadap `.env`, token Keycloak/Gitea, `.runtime/`, `*.runner`, `backups/`, `*.dump`, atau Kubernetes Secret asli. Secret runtime dibuat manual di klaster melalui `kubectl -n capstone create secret generic capstone-app-secret ...`.
