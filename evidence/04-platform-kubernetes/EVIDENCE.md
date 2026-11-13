# Evidence — M04 Platform & Kubernetes (Ticketing Bela Negara Festival)

Dokumentasi bukti untuk domain **Cloud-Native Deployment / Kubernetes (15%)** dan **QS-03 Reliability**.
Seluruh screenshot bukti disimpan di dalam folder `evidence/04-platform-kubernetes/`.

---

## E1 — Cluster k3d/k3s, Local OCI Registry Path, & Declarative Workload (Deployment, Service, Ingress, ConfigMap, Secret)

| Field | Isi |
|---|---|
| **Scope** | Orkestrasi cluster Kubernetes lokal (`k3d` v5.9.0 / `k3s` v1.35.5+k3s1), jalur distribusi image melalui *Local OCI Registry* (`localhost:5001` -> `registry:5000`), serta deployment deklaratif Kustomize (`deployment/gitops/overlays/dev`) di namespace `capstone`. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | Image `registry:5000/student/capstone-app:m04-v1`, `deployment/gitops/base/{namespace,configmap,deployment,service,ingress,ingress-metrics}.yaml`, k3d `v5.9.0`, k3s `v1.35.5+k3s1`. |
| **Timestamp** | 2026-11-13 14:03–14:15 WIB |
| **Method** | (1) Menjalankan `create-cluster.ps1` (1 control-plane `k3d-capstone-server-0` `172.23.0.6` + 1 worker `k3d-capstone-agent-0` `172.23.0.7`). (2) Build & push image `localhost:5001/student/capstone-app:m04-v1`. (3) Membuat `capstone-app-secret` secara manual via `kubectl create secret` (tidak disimpan di Git). (4) Deploy via `kubectl apply -k .\deployment\gitops\overlays\dev` dan verifikasi lewat Traefik Ingress (`http://127.0.0.1:8088` dengan header `Host: capstone.localhost`). |
| **Observation** | Kedua node berstatus `Ready`. Image `m04-v1` terdaftar di `/v2/student/capstone-app/tags/list` dan berhasil ditarik oleh node k3d dari `registry:5000`. Pod `capstone-app-786fcb4c6-rpcrj` mencapai status `1/1 Running` (`0` restart). Endpoint `/q/health/ready` mengembalikan `"status": "UP"` (termasuk `Database connections health check: UP`) dan `/api/ticket-types` melayani data katalog melalui Traefik Ingress. |
| **Interpretation** | Membuktikan pemisahan antara *application code*, *immutable container image*, *declarative configuration* (`ConfigMap`), dan *runtime secret* (`Secret`). Catatan teknis jaringan Windows: komunikasi pod ke layanan Compose di jaringan `capstone-net` menggunakan DNS container internal (`capstone-postgres:5432` dan `capstone-keycloak:8080`), serta API server kubeconfig diarahkan ke `https://127.0.0.1:6550` agar tidak terblokir firewall Windows pada antarmuka IP hotspot (`host.docker.internal`). |
| **Limitation** | Kedua node k3s berjalan sebagai container Docker di satu host laptop yang sama, sehingga belum membuktikan ketahanan terhadap kegagalan mesin fisik (IaaS host/zone failure). |
| **Decision supported** | Mendukung **ADR-003 (Provider-Neutral Architecture)** dan **ADR-007 (Docker & Kubernetes Orchestration)**. |

---

## E2 — Health Probes (Readiness & Liveness) dan Resource Baseline (`kubectl top`)

| Field | Isi |
|---|---|
| **Scope** | Konfigurasi *Liveness Probe*, *Readiness Probe*, serta pengukuran penggunaan CPU dan memori aktual pod (`kubectl top nodes` & `kubectl -n capstone top pods`). |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `deployment/gitops/base/deployment.yaml` (`requests: 100m CPU, 192Mi Memory`; `limits: 500m CPU, 512Mi Memory`). |
| **Timestamp** | 2026-11-13 14:16 WIB |
| **Method** | Inspeksi manifest aktif dengan `kubectl -n capstone describe deployment capstone-app` dan pengukuran metrik resource runtime menggunakan `kubectl top nodes` serta `kubectl -n capstone top pods`. |
| **Observation** | Readiness probe (`/q/health/ready`, delay 5s, period 5s) dan Liveness probe (`/q/health/live`, delay 10s, period 10s) aktif. Konsumsi aktual pod `capstone-app` saat melayani trafik awal adalah **`105m CPU` dan `184Mi Memory`** (sangat dekat dengan *requests* `100m / 192Mi` dan jauh di bawah *limits* `500m / 512Mi`). Node `k3d-capstone-server-0` memakai `225m CPU / 723Mi (19%)` dan `k3d-capstone-agent-0` memakai `147m CPU / 416Mi (10%)`. |
| **Interpretation** | Readiness probe melindungi pengguna dari menerima error ketika aplikasi baru menyala atau ketika koneksi PostgreSQL belum siap (Traefik menahan trafik sampai `/q/health/ready` mengembalikan HTTP 200). Angka `105m / 184Mi` membuktikan alokasi *requests* `100m / 192Mi` sudah proporsional (*right-sized*) untuk profil Quarkus JVM di laptop 8 GB. |
| **Limitation** | Pengukuran `kubectl top` ini diambil pada beban *idle/low-traffic*; pengukuran pada beban puncak (load test) dievaluasi lebih lanjut pada Milestone 07. |
| **Decision supported** | Menjadi baseline kapasitas untuk domain **Capacity & FinOps** dan mencegah *OOMKilled* di lingkungan laptop terbatas. |

---

## E3 — QS-03 Reliability: Pod Failure, Kubernetes Self-Healing, & Data Persistence

| Field | Isi |
|---|---|
| **Scope** | Pengujian ketahanan orkestrasi (**QS-03 Reliability**): penghentian paksa pod aplikasi (`kubectl delete pod`) dan verifikasi ketersediaan data transaksi pasca-pemulihan. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `deployment.apps/capstone-app` (`replicas: 1`), PostgreSQL `17-alpine` (`capstone-postgres`). |
| **Timestamp** | 2026-11-13 14:22 WIB |
| **Method** | Menghapus pod aktif `capstone-app-786fcb4c6-rpcrj` dengan `kubectl -n capstone delete pod -l app=capstone-app`, mengukur waktu sampai `kubectl rollout status` selesai dengan `Stopwatch`, lalu memanggil `GET /api/reports/sales` menggunakan token OIDC role `organizer` (`panitia`). |
| **Observation** | ReplicaSet otomatis membuat pod pengganti **`capstone-app-786fcb4c6-pj4bd`** pada node `k3d-capstone-agent-0` (`10.42.1.6`). Layanan kembali merespons `1/1 Ready` dalam waktu **`33,05 detik`** (memenuhi target hipotesis awal **QS-03 <= 60 detik**). Data transaksi sebelum penghapusan pod tetap utuh (`ordersByStatus: PAID = 2`, `paidRevenue = 200000.00`, `ticketsValid = 2`, `ticketsCheckedIn = 2`, `Presale Reguler available = 96`). |
| **Interpretation** | Membuktikan sifat *stateless* dari pod aplikasi Quarkus dan mekanisme *reconciliation loop* ReplicaSet Kubernetes. Sesuai aturan *Common Security and Fairness Rules* pada panduan dosen, pengujian ini **bukan** klaim *High Availability (HA)* seluruh sistem (karena dengan `replicas: 1` terdapat jeda ~33 detik saat pod baru *booting*, dan database PostgreSQL masih berupa 1 instance). |
| **Limitation** | Pemulihan pod tidak menjamin pemulihan apabila container database PostgreSQL yang mengalami kegagalan (skenario pemulihan database diuji terpisah melalui prosedur *backup & validation restore*). |
| **Decision supported** | Memvalidasi **QS-03 Reliability** dan **Failure Boundary (Application Pod berhenti)** pada dokumen arsitektur Kelompok A04. |
