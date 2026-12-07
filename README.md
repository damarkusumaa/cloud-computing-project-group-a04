# cloud-capstone-a04 â€” Ticketing Bela Negara Festival

Capstone **Modern Cloud Computing** â€” Kelompok A04.
Sistem ticketing satu event (pemesanan â†’ pembayaran â†’ tiket QR â†’ check-in) yang di-deploy, dioperasikan,
diamankan, dan dipulihkan di atas **Common Capstone Infrastructure** (Gitea, Runner, Registry, Keycloak,
PostgreSQL, k3d/k3s, Argo CD, Prometheus/Grafana, Trivy).

| | |
|---|---|
| Case / track | Event Management â€” Ticketing Bela Negara Festival |
| Anggota |  2310512042 - Nabiha Farha Fitriani Zulka / 2410512004 - Alvita Dita Azzahra / 2410512038 - Muhammad Saddam Mufti / 2410512069 - Damar Kusumawardhani |
| Stack aplikasi | Quarkus (Java 21), PostgreSQL 17, Keycloak OIDC |
| Tenancy | Single-tenant (Option B) â€” menunggu persetujuan dosen, lihat `decisions/` |

## Peran repositori

```mermaid
flowchart LR
  GH["GitHub: cloud-capstone-a04<br/>(sumber kebenaran, PR & review)"] -->|"automation/sync/push-to-gitea.ps1<br/>source/"| GA["Gitea: student/capstone-app<br/>(CI: verify, build, Trivy, push)"]
  GH -->|"deployment/gitops/"| GG["Gitea: student/capstone-gitops"]
  GA -->|"CI commit newTag"| GG
  GG -->|"poll & reconcile"| ARGO["Argo CD -> k3d"]
  GG -.->|"pull-from-gitea.ps1"| GH
```

- **GitHub** dipakai untuk kolaborasi tim (branch, PR, review, issue) dan sebagai arsip submission.
- **Gitea lokal** tetap menjadi jalur CI/CD resmi sesuai infra dosen. CI **tidak** pernah `kubectl apply`;
  Argo CD yang me-reconcile cluster. Pemisahan repo app dan gitops tetap terjaga di Gitea.
- Tidak ada GitHub Actions yang men-deploy ke cluster (semua service tetap localhost-only).

## Struktur

```text
â”œâ”€â”€ source/               -> di-split ke Gitea capstone-app (kode Quarkus, Dockerfile, .gitea/workflows/ci.yml)
â”œâ”€â”€ deployment/gitops/    -> di-split ke Gitea capstone-gitops (Kustomize base + overlays/dev)
â”œâ”€â”€ automation/
â”‚   â”œâ”€â”€ common-infra/     paket infrastruktur dosen (salinan; perubahan dicatat di decisions/)
â”‚   â””â”€â”€ sync/             skrip sinkronisasi GitHub <-> Gitea
â”œâ”€â”€ architecture/         diagram, trust/failure boundary, quality scenario
â”œâ”€â”€ decisions/            ADR
â”œâ”€â”€ evidence/             bukti per milestone (jpg + EVIDENCE.md)
â”œâ”€â”€ demo/                 demo script
â”œâ”€â”€ individual-reflections/
â””â”€â”€ docs/                 rencana capstone + dokumen referensi
```

## Quick start (laptop integrasi)

Gunakan **PowerShell 7** (`pwsh`).

```powershell
cd automation/common-infra
Copy-Item infrastructure/.env.example infrastructure/.env
./scripts/doctor.ps1
./scripts/up-core.ps1
./scripts/bootstrap-gitea.ps1
./scripts/create-cluster.ps1
./scripts/bootstrap-project.ps1      # membuat repo Gitea + Actions secret GITOPS_PASSWORD
cd ../..
pwsh automation/sync/push-to-gitea.ps1 -Init -PushOrigin   # SEKALI SAJA: isi Gitea dari monorepo
```

Alur harian ada di [CONTRIBUTING.md](CONTRIBUTING.md).

## Aturan keamanan

- Jangan commit `.env`, token Keycloak/Gitea, file `.runner`, `backups/`, atau Secret Kubernetes asli.
- Secret runtime dibuat manual: `kubectl -n capstone create secret generic capstone-app-secret ...`
- Redaksi password/token di semua screenshot evidence.

## Demo Scripts (M2 – M8 & ADR)

| Tahap / Milestone | Folder Evidence | Command Demo | Keterangan |
|---|---|---|---|
| **0. Persiapan** | — | `.\demo\prep.ps1` | Nyalakan core services + cluster `k3d` + CoreDNS (hemat RAM) |
| **0. Isi Grafik** | `evidence/07-observability-slo/` | `.\demo\fill-grafana.ps1` | Nyalakan Prometheus/Grafana & kirim 60 request ringan |
| **M2 — Application MVP** | `evidence/03-application-data/` | `.\demo\m2-app-data.ps1` | Cek tabel kuota, order `PAID`, dan status tiket QR di PostgreSQL |
| **M3 — Platform Kubernetes** | `evidence/04-platform-kubernetes/` | `.\demo\m3-kubernetes.ps1` | Cek nodes, pods, service, ingress, ConfigMap, Secret, `/q/health/ready` |
| **M4 — CI/CD & GitOps** | `evidence/05-ci-cd-gitops/` | `.\demo\m4-cicd-gitops.ps1` | Cek tag image SHA di Registry, Argo CD `Synced`, & running image |
| **M5 — Observability & SLO** | `evidence/07-observability-slo/` | `.\demo\m5-observability-slo.ps1` | Cek status target Prometheus `UP` |
| **M6 — Security** | `evidence/06-security/` | `.\demo\m6-security.ps1` | Cek hygiene secret di Git, `secret.example.yaml`, & port `127.0.0.1` |
| **M7 — Reliability & Recovery** | `evidence/08-reliability-recovery/` | `.\demo\m7-reliability-recovery.ps1` | Cek file backup `.dump` & validasi data di `capstone_restore_validation` |
| **M8 — Capacity & FinOps** | `evidence/09-capacity-finops/` | `.\demo\m8-capacity-finops.ps1` | Cek `kubectl top nodes`, resource pod, & Argo CD trimmed `0/0` |
| **ADR — Decisions** | `evidence/10-decisions-adr/` | `.\demo\adr.ps1` | Tampilkan daftar 9 Architecture Decision Records (`ADR-001`–`ADR-009`) |

### Endpoint Browser untuk Demo
- **Web UI Ticketing:** http://capstone.localhost:8088/
- **Swagger UI (OpenAPI):** http://capstone.localhost:8088/q/swagger-ui/
- **Keycloak (IAM/Roles):** http://127.0.0.1:8081 (`admin` / `admin`, realm `capstone`)
- **Gitea (Repo & CI Actions):** http://127.0.0.1:3001/student/capstone-app (`student` / `student`)
- **Prometheus (Targets):** http://127.0.0.1:9090/targets
- **Grafana (Dashboard SLO):** http://127.0.0.1:3000/d/a04-ticketing-slo (`admin` / `admin`)
