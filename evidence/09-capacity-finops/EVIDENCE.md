# Evidence — M09 Capacity, FinOps, & Improvement Roadmap (Ticketing Bela Negara Festival)

Dokumentasi bukti untuk domain **Capacity & FinOps (5%)** dan **Improvement Roadmap / Residual Risks**.
Seluruh screenshot bukti (*Capacity Worksheet*, *Observed Resource Usage vs Requests/Limits*, *Unit-Cost Analysis*, dan *Future CloudStack Mapping*) disimpan di dalam folder `evidence/09-capacity-finops/`.

---

## E1 — Resource Baseline, Observed Usage (`kubectl top`), & Rightsizing Analysis

| Field | Isi |
|---|---|
| **Scope** | Evaluasi alokasi *resource requests & limits* Kubernetes dibandingkan terhadap konsumsi CPU dan memori aktual (*observed usage*) pada seluruh komponen sistem Ticketing Bela Negara Festival. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `deployment/gitops/base/deployment.yaml`, `source/Dockerfile` (`-XX:MaxRAMPercentage=70`), output `kubectl top nodes`, `kubectl -n capstone top pods`, dan metrik Prometheus `jvm_memory_used_bytes`. |
| **Timestamp** | 2026-11-17 & 2026-11-24 WIB |
| **Method** | Mengukur penggunaan CPU dan RAM pod menggunakan `kubectl top` serta panel *Container JVM Memory Used vs Max* di Grafana selama kondisi idle dan kondisi beban uji 100 request, lalu menyusun *Capacity & Rightsizing Worksheet*. |
| **Observation** | **Tabel Capacity & Rightsizing Worksheet:**<br/>• **`capstone-app` (Pod k3d)**: Request `100m CPU / 192Mi RAM`, Limit `500m CPU / 512Mi RAM` -> **Observed Usage: `105m CPU` (21% dari limit) dan `184Mi RAM` (36% dari limit)**; *JVM Heap Used* stabil di **~28 MB** dari batas heap **~360 MB**.<br/>• **`k3d-capstone-agent-0` (Worker Node)**: Konsumsi **`147m–1491m CPU (1%–18%)` dan `416Mi–560Mi RAM (10%–14%)`**.<br/>• **`k3d-capstone-server-0` (Control Plane + Argo CD)**: Konsumsi **`225m–3400m CPU (2%–42%)` dan `723Mi–1204Mi RAM (19%–31%)`** setelah pemangkasan komponen opsional Argo CD. |
| **Interpretation** | 1. **Penilaian Request (`100m CPU / 192Mi RAM`)**: Sangat akurat (*well-matched*) terhadap pemakaian nyata (`105m / 184Mi`), sehingga Kubernetes scheduler dapat menjadwalkan pod secara efisien tanpa *under-provisioning*.<br/>2. **Penilaian Limit (`500m CPU / 512Mi RAM`)**: Limit CPU `500m` dibutuhkan untuk menangani lonjakan komputasi saat *JVM startup* dan verifikasi kriptografi `SHA-512 / OIDC JWKS`. Namun, karena *working set* memori total container stabil di `184Mi` dan *JVM Heap* hanya `~28Mi`, limit memori `512Mi` masih memiliki *headroom* 64% (**sedikit *over-provisioned***) dan dapat di-*rightsize* menjadi **`384Mi`** tanpa memicu `OOMKilled` maupun memangkas kontrol keamanan/reliabilitas.<br/>3. **Efisiensi FinOps di Laptop 8 GB**: Mematikan 3 controller opsional Argo CD (`dex-server`, `notifications-controller`, `applicationset-controller` -> `replicas=0`), menyatukan Web UI + REST API dalam 1 container Quarkus, serta menyalakan *profile* `ci` dan `observability` secara bertahap terbukti menghemat **~800 MB – 1,2 GB RAM**. |
| **Limitation** | Pengukuran dilakukan pada 1 replika pod dengan beban uji sekuensial/konkuren skala praktikum; pada saat *flash sale* ribuan pengguna serentak, kebutuhan koneksi pool JDBC akan meningkatkan pemakaian memori heap sebesar ~15–20%. |
| **Decision supported** | Menjawab pertanyaan defense *"Which resource is currently over- or under-provisioned?"* dengan data terukur dan mendukung keputusan *rightsizing* tanpa melemahkan kontrol sistem. |

---

## E2 — Capacity Planning & Simple Cost / Unit-Cost Rationale (Pemetaan ke IaaS / CloudStack)

| Field | Isi |
|---|---|
| **Scope** | Estimasi kebutuhan kapasitas dan analisis biaya (*cost & unit-cost model*) ketika sistem Ticketing Bela Negara Festival dipindahkan dari k3d laptop lokal ke infrastruktur **IaaS / Private Cloud (Apache CloudStack)** atau VPS Cloud setara. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | Panduan Infrastruktur Bagian 24 (*Future Mapping to Real CloudStack*) dan Guideline Capstone Bagian 7 (*Capacity / FinOps*). |
| **Timestamp** | 2026-11-24 05:46 WIB |
| **Method** | Menghitung kapasitas target event **Bela Negara Festival** (target kapasitas: **5.000 tiket terjual**, puncak penjualan *ticket drop* selama 2 jam pertama, dan operasional *check-in* selama 1 hari festival), memetakan komponen ke topologi VM IaaS, lalu menghitung biaya total dan **Unit Cost per Tiket Terjual**. |
| **Observation** | **Asumsi Topologi & Biaya IaaS (CloudStack / VPS Setara):**<br/>1. **VM-1 (`k3s-server` + Ingress + Argo CD + Observability)**: `2 vCPU, 4 GB RAM, 40 GB SSD` = **Rp 180.000 / bulan**.<br/>2. **VM-2 (`k3s-agent` — menjalankan 2 replika `capstone-app` @ 384Mi RAM)**: `2 vCPU, 4 GB RAM, 40 GB SSD` = **Rp 180.000 / bulan** (kapasitas throughput pada `p95 = 175 ms` dengan 2 replika mampu melayani > 100 transaksi pesanan/detik atau > 360.000 request/jam, sangat mencukupi untuk 5.000 pengunjung).<br/>3. **VM-3 (`PostgreSQL 17` + Volume Backup Terpisah 20 GB)**: `1 vCPU, 2 GB RAM, 40 GB SSD` = **Rp 90.000 / bulan**.<br/>• **Total Biaya Infrastruktur Bulanan (Full Month)**: **Rp 450.000 / bulan**.<br/>• **Biaya Jendela Event Aktif (10 Hari: H-7 penjualan s.d. H+2 laporan)**: **Rp 150.000** (*pay-as-you-go / on-demand provisioning*).<br/>• **Unit Cost per Tiket Terjual**: `Rp 150.000 / 5.000 tiket` = **Rp 30 per tiket** (atau `Rp 90 per tiket` jika menyala 1 bulan penuh). Dibandingkan harga tiket Presale Reguler (`Rp 50.000`), biaya infrastruktur cloud hanya mengambil porsi **0,06% – 0,18% dari harga tiket**. |
| **Interpretation** | Analisis *unit-cost* ini membuktikan **Cloud Rationale** kelompok A04: karena beban trafik festival bersifat *musiman/bursty* (hanya ramai saat *ticket drop* dan hari-H *check-in*), model cloud *on-demand* memungkinkan panitia menyalakan kapasitas 2 node hanya selama 10 hari periode event (**Rp 150.000**), jauh lebih ekonomis dibandingkan membeli server fisik permanen atau menyewa server dedicated tahunan. |
| **Limitation** | Perhitungan biaya menggunakan tarif referensi IaaS/VPS lokal standar dan belum memasukkan biaya potongan *MDR (Merchant Discount Rate)* dari penyedia Payment Gateway komersial (yang umumnya dibebankan per transaksi ke pembeli). |
| **Decision supported** | Memenuhi persyaratan **Capacity & FinOps** pada rubrik penilaian (transparansi asumsi kapasitas, *headroom*, dan *unit-cost per business transaction*). |

---

## E3 — Residual Risks & Prioritized Improvement Roadmap (Menuju CloudStack Produksi)

| Field | Isi |
|---|---|
| **Scope** | Daftar risiko tersisa (*residual risks*) dari implementasi baseline praktikum saat ini beserta peta jalan pengembangan terprioritas (*prioritized improvement roadmap*). |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | Dokumen Proposal Kelompok A04 Bagian 1.6 & 4, serta Guideline Capstone Bagian 11 & 15.1. |
| **Timestamp** | 2026-11-24 05:46 WIB |
| **Method** | Mengevaluasi batasan yang belum teruji pada lingkungan k3d 1-laptop dan menyusun urutan prioritas perbaikan berdasarkan dampak terhadap *Reliability*, *Security*, dan *Scalability*. |
| **Observation & Interpretation** | **Dua Risiko Residual Utama (Residual Risks):**<br/>1. **RR-01 (Single-Host & Single-DB SPOF)**: Seluruh node k3d dan container PostgreSQL masih berjalan di atas satu laptop fisik yang sama, sehingga kegagalan mesin host akan menghentikan seluruh layanan.<br/>2. **RR-02 (Cold-Start OIDC & Interval RPO Backup)**: Transaksi pertama pasca-restart mengalami latensi *cold-start* ~6,4 detik saat mengunduh JWKS Keycloak, dan RPO database masih bergantung pada interval `pg_dump` periodik (belum *real-time* <= 5 menit).<br/><br/>**Prioritized Improvement Roadmap:**<br/>• **Prioritas 1 (Migrasi Substrat ke Apache CloudStack IaaS)**: Memindahkan cluster dari k3d laptop ke VM Linux di CloudStack (memisahkan VM `k3s-server`, `k3s-agent`, dan `PostgreSQL` pada *Security Group* dan *Virtual Volume* terpisah) tanpa mengubah manifest GitOps aplikasi.<br/>• **Prioritas 2 (High Availability App & HPA)**: Menaikkan `replicas: 2` pada `capstone-app` ditambah `HorizontalPodAutoscaler` (berdasarkan target CPU 70%) dan `startupProbe` / *warmup endpoint* untuk menghilangkan jeda 33 detik saat *pod fail-over* serta menghilangkan lonjakan latensi *cold-start*.<br/>• **Prioritas 3 (PostgreSQL WAL Archiving / PITR & Off-Host Object Storage)**: Mengaktifkan *Write-Ahead Log (WAL) archiving* ke Object Storage (MinIO/S3) agar target **RPO <= 5 menit** tercapai secara nyata.<br/>• **Prioritas 4 (Multi-Tenancy Option A & Blocking DevSecOps Gate)**: Mengaktifkan kolom `tenant_id` + *PostgreSQL Row-Level Security (RLS)* berbasis klaim grup Keycloak (`tenant-a` / `tenant-b`) agar platform dapat melayani banyak kepanitiaan event di kampus, serta mengubah Trivy CI gate menjadi `--exit-code 1 --ignore-unfixed` untuk CVE `CRITICAL`. |
| **Limitation** | Implementasi item roadmap ini menunggu ketersediaan akses lingkungan laboratorium CloudStack IaaS dan persetujuan ruang lingkup lanjutan. |
| **Decision supported** | Menutup persyaratan **Deliverable Roadmap & Residual Risks** serta mempersiapkan jawaban untuk pertanyaan defense *"What would change when the workload moves from k3d to a real IaaS/private-cloud platform?"*. |
