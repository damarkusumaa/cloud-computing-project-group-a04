# Evidence — M07 Observability & SLO (Ticketing Bela Negara Festival)

Dokumentasi bukti untuk domain **Observability & Operations (10%)** dan **Service Objective (SLI/SLO)**.
Seluruh screenshot bukti (Prometheus Targets, Grafana Service-Owner Dashboard, dan hasil pengukuran SLI/SLO + Log Pod) disimpan di dalam folder `evidence/07-observability-slo/`.

---

## E1 — Prometheus Target Scraping & Konfigurasi Ingress Metrics (`/q/metrics`)

| Field | Isi |
|---|---|
| **Scope** | Pengumpulan metrik operasional dan bisnis dari pod `capstone-app` di cluster `k3d` oleh **Prometheus `v3.15.1`** (`http://127.0.0.1:9090/targets`). |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `automation/common-infra/infrastructure/prometheus/prometheus.yml`, `deployment/gitops/base/ingress-metrics.yaml`, Prometheus `v3.15.1`, Quarkus Micrometer Registry Prometheus `3.40.1.2`. |
| **Timestamp** | 2026-11-17 11:42–11:49 WIB |
| **Method** | (1) Membuat objek `Ingress` khusus `capstone-app-metrics` untuk path `/q/metrics` tanpa filter `Host` agar scraper Prometheus tidak terkena HTTP 404 dari aturan host `capstone.localhost`. (2) Mengarahkan target scrape `capstone-app` di `prometheus.yml` ke `k3d-capstone-serverlb:80` di dalam jaringan Docker `capstone-net`. (3) Memverifikasi status melalui UI Prometheus (`/targets`) dan API `/api/v1/targets`. |
| **Observation** | Kedua scrape pool (`capstone-app` pada `http://k3d-capstone-serverlb:80/q/metrics` dan `prometheus` pada `http://localhost:9090/metrics`) berstatus **`UP (1/1)`** dengan `lastError` kosong dan interval scrape 10 detik. |
| **Interpretation** | Mengatasi kendala bawaan paket infrastruktur di mana Prometheus tidak mengirimkan header `Host: capstone.localhost` saat men-scrape port ingress 8088, serta menghindari blokir firewall Windows pada `host.docker.internal` dengan menggunakan DNS internal jaringan `capstone-net` (`k3d-capstone-serverlb:80`). |
| **Limitation** | Pada lingkungan produksi, endpoint `/q/metrics` tidak boleh dibuka pada Ingress publik tanpa pembatasan IP/autentikasi, melainkan di-scrape secara internal di dalam cluster menggunakan *Prometheus Operator / ServiceMonitor*. Selain itu, karena scrape melewati load balancer service, metrik counter paling akurat saat `replicas = 1`. |
| **Decision supported** | Mendukung visibilitas metrik *end-to-end* untuk evaluasi SLI/SLO pada arsitektur *Modular Monolith* Kelompok A04. |

---

## E2 — Service-Owner Dashboard di Grafana (Metrik Operasional, JVM, & Metrik Bisnis Ticketing)

| Field | Isi |
|---|---|
| **Scope** | Visualisasi kesehatan layanan dan metrik bisnis Ticketing Bela Negara Festival pada **Grafana `v13.2.4`** (`http://127.0.0.1:3000/d/a04-ticketing-slo`, definisi tersimpan di `grafana-dashboard.json`). |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `evidence/07-observability-slo/grafana-dashboard.json`, `TicketingService.java`, `MetricsConfig.java`, Grafana `13.2.4`. |
| **Timestamp** | 2026-11-17 11:48 WIB |
| **Method** | Mengimpor dashboard *service-owner* kustom (bukan dashboard default) yang memadukan 4 sinyal utama: (1) *SLO Availability (%)*, (2) *SLI Request Latency*, (3) *Business Metrics* (`ticketing_orders_total`, `ticketing_payment_notifications_total`, `ticketing_checkin_total`), (4) *HTTP Request Rate per Endpoint & Status*, serta (5) *Container JVM Heap Memory Used vs Max*. |
| **Observation** | Setelah pengujian beban 100 request (80 `GET /api/ticket-types`, 10 `POST /api/orders`, 10 `POST /sim/pay/{orderCode}`), dashboard menampilkan **SLO Availability `100.00%`**, **`ticketing_orders_total{result="created"} = 10`**, **`ticketing_payment_notifications_total{result="applied"} = 10`**, distribusi trafik per endpoint (`200` dan `201`), serta penggunaan memori *JVM Heap Used* stabil di kisaran **~25–30 MB** dari batas maksimum **~360 MB** (`-XX:MaxRAMPercentage=70` pada limit container `512Mi`). |
| **Interpretation** | Sesuai ketentuan penilaian (*"Operational telemetry is meaningful and not only a default dashboard screenshot"*), dashboard ini memungkinkan *Panitia / Service Owner* memantau korelasi langsung antara trafik HTTP teknis dan transaksi bisnis (apakah lonjakan trafik menghasilkan pesanan `created` atau ditolak `sold_out`, serta apakah terdapat serangan/duplikasi callback pembayaran). |
| **Limitation** | Retensi TSDB Prometheus lokal diset 3 hari (`--storage.tsdb.retention.time=3d`) untuk menghemat ruang disk laptop. |
| **Decision supported** | Memvalidasi konfigurasi batas memori JVM (`MaxRAMPercentage=70` pada limit `512Mi`) di mana *headroom* memori heap masih sangat aman (>85% bebas) selama beban uji. |

---

## E3 — Pengukuran SLI/SLO, Health Checks (`/q/health`), & Operational Logs (`kubectl logs`)

| Field | Isi |
|---|---|
| **Scope** | Evaluasi pencapaian target **SLI/SLO** (QS-01 Performance & Availability) pada beban uji 100 request melalui Traefik Ingress (`:8088`), pemeriksaan `/q/health`, dan inspeksi log runtime pod Kubernetes. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `deployment.apps/capstone-app` (image `registry:5000/student/capstone-app:e0a31efab8bc`), `evidence/07-observability-slo/slo.md`. |
| **Timestamp** | 2026-11-17 11:49 WIB |
| **Method** | Menjalankan 100 request berurutan dan terukur (`Stopwatch`) melalui `http://127.0.0.1:8088` (80 pembacaan katalog + 20 transaksi tulis berautentikasi OIDC untuk pemesanan dan pembayaran), menghitung persentil latensi (`p50`, `p95`, `p99`) serta rasio keberhasilan (non-5xx), lalu mengambil output `/q/health` dan `kubectl -n capstone logs deployment/capstone-app`. |
| **Observation** | **Hasil pengukuran SLI terhadap SLO:**<br/>• **SLI Availability**: **`100%`** (`100` sukses, `0` error 5xx) -> **MEMENUHI SLO `>= 99.0%`** (sisa *error budget* 100%).<br/>• **SLI Latency `p50` (Median)**: **`9,41 ms`**.<br/>• **SLI Latency `p95`**: **`175,04 ms`** -> **MEMENUHI SLO `p95 <= 2.000 ms (2 detik)`**.<br/>• **SLI Latency `p99` / Max**: **`6.421,23 ms (~6,4 detik)`**.<br/>• **Health & Logs**: `/q/health` mengembalikan `status: UP` (`Database connections health check: UP`), dan log pod menunjukkan skema Flyway `v2` tervalidasi di PostgreSQL 17.11 dengan profil `prod` aktif. |
| **Interpretation** | Nilai **`p50 = 9,41 ms`** dan **`p95 = 175,04 ms`** membuktikan bahwa setelah JVM *warm-up*, eksekusi transaksi atomik PostgreSQL dan validasi token berjalan sangat cepat (di bawah 200 ms, atau <10% dari batas anggaran latensi 2 detik). Nilai outlier pada **`p99 / Max = 6,42 detik`** terjadi tepat pada transaksi pertama ketika pod Quarkus melakukan *cold-start* pengunduhan kunci publik JWKS dari `capstone-keycloak:8080` dan menginisialisasi koneksi awal ke PostgreSQL. |
| **Limitation** | Pengujian beban dilakukan dari host laptop yang sama dengan cluster k3d (1 replika pod dengan batas CPU `500m`), sehingga mengukur karakteristik lingkungan praktikum lokal dan bukan batas kapasitas infrastruktur cloud produksi multi-node. |
| **Decision supported** | Memvalidasi bahwa target **SLO Availability >= 99%** dan **SLO Latency p95 <= 2 detik** tercapai pada beban uji, serta memberikan rekomendasi operasional: gunakan *warmup request* pasca-rollout atau tingkatkan `initialDelaySeconds` / `startupProbe` agar latensi *cold-start* OIDC pertama tidak dialami oleh pengunjung pertama saat penjualan tiket dibuka. |
