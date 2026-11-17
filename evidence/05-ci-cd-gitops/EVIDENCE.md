# Evidence — M05 CI/CD & GitOps (Ticketing Bela Negara Festival)

Dokumentasi bukti untuk domain **CI/CD & GitOps / Delivery Control (10%)** dan **Security Operations / Trivy Scan**.
Seluruh screenshot bukti disimpan di dalam folder `evidence/05-ci-cd-gitops/`.

---

## E1 — Automated CI Pipeline (Gitea Actions + Runner) & Immutable Artifact Publication

| Field | Isi |
|---|---|
| **Scope** | Pipeline Continuous Integration (`.gitea/workflows/ci.yml`) pada repositori `student/capstone-app` yang dieksekusi oleh `capstone-local-runner` (Gitea Runner `v5.1.1`) hingga publikasi artefak container ke *Local OCI Registry* (`localhost:5001`). |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | Commit `e0a31efab8bc` (`student/capstone-app`), image `localhost:5001/student/capstone-app:e0a31efab8bc` (`registry:5000/student/capstone-app:e0a31efab8bc`), Gitea `28.2.0`, Gitea Runner `5.1.1`. |
| **Timestamp** | 2026-11-17 11:08–11:19 WIB |
| **Method** | Mendorong kode aplikasi melalui `automation/sync/push-to-gitea.ps1` ke Gitea lokal. Workflow `capstone-ci` otomatis menjalankan tahapan: `Checkout` -> `Tool versions` -> `Verify application` (`mvn -B verify` terhadap database `capstone_test`) -> `docker build` -> `Trivy scan` -> `docker push` -> `git commit & push` tag baru ke `student/capstone-gitops`. |
| **Observation** | Seluruh tahapan workflow `build-test-scan-publish` lulus (`Success`). Artefak image immutable dengan tag Git SHA 12 karakter **`e0a31efab8bc`** berhasil terpublikasi di registry lokal (`{"name":"student/capstone-app","tags":["m04-v1","e0a31efab8bc"]}`). |
| **Interpretation** | Membuktikan bahwa setiap perubahan kode melewati gerbang verifikasi otomatis (termasuk pengujian konkurensi QS-02, idempotensi QS-05, QR check-in QS-06, dan otorisasi QS-04) sebelum dikemas menjadi image immutable yang tertelusur langsung ke commit Git. Sesuai batas arsitektur panduan dosen, job CI **tidak** menjalankan `kubectl apply`. |
| **Limitation** | Gitea Runner di lingkungan praktikum lokal menggunakan `/var/run/docker.sock` milik host (akses setara *root* pada daemon Docker lokal), sehingga hanya aman untuk repositori mahasiswa tepercaya dan tidak boleh dipakai sebagai *shared multi-tenant runner* produksi. |
| **Decision supported** | Memenuhi kontrol *Delivery Automation* pada baseline rekayasa cloud dan menjaga pemisahan wewenang antara CI (pembuat artefak) dan CD (Argo CD). |

---

## E2 — Container Vulnerability Scanning dengan Trivy & Interpretasi Risiko

| Field | Isi |
|---|---|
| **Scope** | Pemindaian kerentanan keamanan (*vulnerability scanning*) pada image `localhost:5001/student/capstone-app:e0a31efab8bc` menggunakan **Trivy `v0.76.0`** di dalam pipeline CI. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `aquasec/trivy:0.76.0`, base image `eclipse-temurin:21-jre`, Quarkus `3.40.1.2`. |
| **Timestamp** | 2026-11-17 11:15 WIB |
| **Method** | Menjalankan `trivy image --timeout 15m --scanners vuln --skip-version-check --severity HIGH,CRITICAL --exit-code 0` dengan volume persisten `trivy-cache:/root/.cache/` agar database CVE dan `javadb` tidak diunduh ulang pada setiap eksekusi. |
| **Observation** | Trivy berhasil memindai paket OS (`ubuntu/debian` layer pada `eclipse-temurin:21-jre`) serta dependensi Java (`target/quarkus-app/lib/`). Pipeline menggunakan mode *reporting gate* (`--exit-code 0`) sehingga laporan kerentanan tercatat di log CI untuk dianalisis tanpa memblokir deployment eksperimen awal. |
| **Interpretation** | Pemindaian Trivy memberikan visibilitas terhadap CVE pada *base image* OS maupun pustaka pihak ketiga Java. Temuan pada tingkat OS base image dimitigasi dengan memperbarui tag `eclipse-temurin:21-jre` secara berkala dan menjalankan container sebagai non-root (`USER 1001`), sedangkan temuan pada pustaka aplikasi dimitigasi melalui pembaruan BOM Quarkus. |
| **Limitation** | Pemindaian statis image oleh Trivy **tidak** membuktikan bahwa aplikasi bebas dari celah logika bisnis (seperti *broken access control* atau *race condition*), sehingga tetap wajib dikombinasikan dengan pengujian otorisasi negatif (QS-04) dan konkurensi (QS-02/QS-06). |
| **Decision supported** | Mendukung tahapan *DevSecOps reporting gate* pada panduan infrastruktur; pada tahap kematangan berikutnya, kebijakan dapat ditingkatkan menjadi *blocking gate* (`--exit-code 1`) untuk kerentanan `CRITICAL` yang memiliki *fix* tersedia. |

---

## E3 — GitOps Reconciliation, End-to-End Traceability, & Drift Self-Healing (Argo CD)

| Field | Isi |
|---|---|
| **Scope** | Reconcile otomatis oleh **Argo CD** dari repositori `student/capstone-gitops` (`overlays/dev`) ke namespace `capstone` di cluster `k3d`, serta pengujian *self-healing* terhadap perubahan manual (*configuration drift*). |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `student/capstone-gitops` revision **`5f259340732550bbb934ae3d48e352a0e745c7e2`** (`deploy: capstone-app e0a31efab8bc`), Argo CD `stable` manifest pada namespace `argocd`. |
| **Timestamp** | 2026-11-17 11:20 WIB |
| **Method** | (1) Memverifikasi commit otomatis CI pada `overlays/dev/kustomization.yaml` (`newTag: e0a31efab8bc`). (2) Mengecek status aplikasi Argo CD (`kubectl -n argocd get applications.argoproj.io -o wide`) dan image aktif pada Deployment. (3) Menguji *drift* dengan mengubah replika secara manual (`kubectl -n capstone scale deployment capstone-app --replicas=2`) lalu mengamati rekonsiliasi otomatis Argo CD setelah 6 detik. |
| **Observation** | Argo CD melaporkan status **`Synced`** pada revision `5f259340732550bbb934ae3d48e352a0e745c7e2`. Deployment `capstone-app` di cluster k3d telah ter-update menjalankan `registry:5000/student/capstone-app:e0a31efab8bc`. Saat replika diubah manual ke `2`, kebijakan `selfHeal: true` pada Argo CD otomatis mengembalikan jumlah replika menjadi **`1/1`** sesuai deklarasi di Git. |
| **Interpretation** | Membuktikan *end-to-end traceability* dari source commit -> CI run -> OCI image tag -> GitOps commit -> running Kubernetes pod, sekaligus membuktikan bahwa Git adalah satu-satunya sumber kebenaran (*single source of truth*) untuk *desired state* cluster. Catatan kompatibilitas: manifest Argo CD diinstal dari cabang resmi `stable` karena tag `v3.5.6` pada `.env.example` mengembalikan HTTP 404 di repositori GitHub `argoproj/argo-cd`. |
| **Limitation** | Repositori `capstone-gitops` diset publik di dalam instance Gitea lokal agar Argo CD dapat membacanya tanpa kredensial tambahan sesuai baseline kelas. |
| **Decision supported** | Memvalidasi model operasional GitOps (`prune: true`, `selfHeal: true`) dan mendukung strategi efisiensi memori pada laptop 8 GB dengan menonaktifkan komponen opsional Argo CD (`dex-server`, `notifications-controller`, `applicationset-controller` diset `replicas=0`). |
