# cloud-capstone-a04 — Ticketing Bela Negara Festival

Capstone **Modern Cloud Computing** — Kelompok A04.
Sistem ticketing satu event (pemesanan → pembayaran → tiket QR → check-in) yang di-deploy, dioperasikan,
diamankan, dan dipulihkan di atas **Common Capstone Infrastructure** (Gitea, Runner, Registry, Keycloak,
PostgreSQL, k3d/k3s, Argo CD, Prometheus/Grafana, Trivy).

| | |
|---|---|
| Case / track | Event Management — Ticketing Bela Negara Festival |
| Anggota |  2310512042 - Nabiha Farha Fitriani Zulka / 2410512004 - Alvita Dita Azzahra / 2410512038 - Muhammad Saddam Mufti / 2410512069 - Damar Kusumawardhani |
| Stack aplikasi | Quarkus (Java 21), PostgreSQL 17, Keycloak OIDC |
| Tenancy | Single-tenant (Option B) — menunggu persetujuan dosen, lihat `decisions/` |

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
├── source/               -> di-split ke Gitea capstone-app (kode Quarkus, Dockerfile, .gitea/workflows/ci.yml)
├── deployment/gitops/    -> di-split ke Gitea capstone-gitops (Kustomize base + overlays/dev)
├── automation/
│   ├── common-infra/     paket infrastruktur dosen (salinan; perubahan dicatat di decisions/)
│   └── sync/             skrip sinkronisasi GitHub <-> Gitea
├── architecture/         diagram, trust/failure boundary, quality scenario
├── decisions/            ADR
├── evidence/             bukti per milestone (jpg + EVIDENCE.md)
├── demo/                 demo script
├── individual-reflections/
└── docs/                 rencana capstone + dokumen referensi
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
