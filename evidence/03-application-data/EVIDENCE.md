# Evidence — M03 Application & Data (Ticketing Bela Negara Festival)

Gambar bukti utama: [`03_evidence.jpg`](./03_evidence.jpg) (Panel A, B, C, D).

---

## E1 — End-to-End Core Business Workflow & Meaningful Persistence (Panel A & C)

| Field | Isi |
|---|---|
| **Scope** | Alur bisnis utama aplikasi Ticketing Bela Negara Festival (`capstone-app` Quarkus 3.40.1.2 + PostgreSQL 17-alpine + Keycloak 26.8.1): katalog tiket -> reservasi kuota atomik -> verifikasi pembayaran -> penerbitan QR token -> validasi check-in. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `source/` (`id.a04:capstone-app:1.0.0-SNAPSHOT`), Flyway migration `V1__schema.sql` & `V2__seed.sql`, PostgreSQL `17-alpine`, Keycloak `26.8.1`. |
| **Timestamp** | 2026-11-13 12:09 WIB |
| **Method** | Login OIDC ke Keycloak (`usera` & `operator`), eksekusi `POST /api/orders` (2 tiket Presale Reguler), `POST /sim/pay/BNF-81289A5ED9` (3x callback), `GET /api/my/tickets`, `POST /api/checkin`, dilanjutkan inspeksi tabel `ticket_type`, `orders`, dan `ticket` via `psql`. |
| **Observation** | Order `BNF-81289A5ED9` terbuat (`amount = 100000.00`, `status = PAID`). Kuota `Presale Reguler` berkurang dari `100` menjadi `98`. Dua tiket QR unik diterbitkan (`id=1` dan `id=2`). Saat `operator` memindai tiket #1, status berubah menjadi `USED` (`used_by = operator`). |
| **Interpretation** | Membuktikan bahwa aturan bisnis end-to-end dan *meaningful persistence* berjalan benar di atas database relasional dengan penegakan *foreign key* serta *check constraint* (`available >= 0 AND available <= quota`). |
| **Limitation** | Pengujian dilakukan pada lingkungan lokal satu instance aplikasi dan menggunakan *Payment Simulator* internal (bukan *webhook* dari jaringan publik karena batasan *localhost-only* infrastruktur praktikum). |
| **Decision supported** | Mendukung **ADR-001 (Modular Monolith)** dan **ADR-002 (PostgreSQL Relational Database)** sebagai fondasi transaksi sebelum dideploy ke Kubernetes pada Milestone 04. |

---

## E2 — Pencegahan Overselling / QS-02 Data Integrity (Panel B)

| Field | Isi |
|---|---|
| **Scope** | Pengujian konkurensi pemesanan tiket (`TicketingMilestone03Test#testQs02PreventOversellingUnderConcurrency`) pada `TicketType #3 (Flash Sale)` dengan sisa kuota `1`. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `source/src/test/java/id/a04/ticketing/TicketingMilestone03Test.java`, JUnit 5 / Quarkus Test `3.40.1.2`. |
| **Timestamp** | 2026-11-13 11:24 WIB |
| **Method** | Menjalankan 20 *thread* paralel serentak (`CountDownLatch`) yang memanggil `createOrder` untuk memperebutkan 1 tiket tersisa (`.\mvnw.cmd test`). |
| **Observation** | Dari 20 request bersamaan, tepat **1 pesanan berhasil (`201 Created`)** dan **19 pesanan ditolak (`409 Conflict - SOLD_OUT`)**. Nilai `available` di database berakhir tepat `0` (tidak negatif). |
| **Interpretation** | Pernyataan SQL atomik `UPDATE ticket_type SET available = available - ? WHERE id = ? AND available >= ?` memaksa *row-level locking* di PostgreSQL sehingga *race condition* tereliminasi tanpa memerlukan *distributed lock* eksternal. |
| **Limitation** | Beban konkurensi dibangkitkan dari 20 thread pada satu JVM uji; latensi pada skala ribuan koneksi perlu diuji terpisah pada Milestone 07 (Observability & SLO). |
| **Decision supported** | Memvalidasi desain kontrol konkurensi database pada **ADR-002** dan menutup risiko *Overselling akibat request bersamaan* pada *Initial Risk Register*. |

---

## E3 — Idempotensi Callback Pembayaran (QS-05) & Anti-Double Check-in QR (QS-06) (Panel B & D)

| Field | Isi |
|---|---|
| **Scope** | Penanganan callback pembayaran berulang (`/sim/pay/{code}` & `/api/payments/notify`) serta pencegahan penggunaan ulang QR code saat check-in (`/api/checkin`). |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `TicketingService.java` (`handlePaymentNotification`, `checkinTicket`) & `TicketingMilestone03Test.java`. |
| **Timestamp** | 2026-11-13 12:09 WIB |
| **Method** | (1) Mengirim callback pembayaran sukses 5x di automated test dan 3x di runtime live untuk `BNF-81289A5ED9`. (2) Memindai token QR `TKT--inBFlH_cOqdo5l30c4TmZbETubf6mAZ` dua kali oleh `operator`. |
| **Observation** | (1) Callback ke-2 s.d. ke-5 mengembalikan `idempotentDuplicate = true` dan `ticketsIssued` tetap `2` (tidak ada tiket ganda). (2) Scan QR pertama mengembalikan `200 OK (CHECKIN_VALID)`, sedangkan scan kedua dengan QR yang sama ditolak `HTTP 409 (TICKET_ALREADY_USED)`. |
| **Interpretation** | Kombinasi verifikasi signature SHA-512, pengecekan status order `FOR UPDATE`, constraint `UNIQUE (order_id, seq)`, dan update atomik `WHERE token_hash = ? AND status = 'VALID'` efektif mencegah duplikasi tiket maupun penyalahgunaan QR code. |
| **Limitation** | Validasi QR membutuhkan konektivitas aktif dari perangkat petugas check-in ke API dan database (mode check-in *offline* berada di luar *scope* awal sesuai ADR-005). |
| **Decision supported** | Mendukung **ADR-004 (Payment Verification & Idempotency)**, **ADR-005 (Server-side QR Validation)**, dan **ADR-008 (Local Payment Simulator Adapter)**. |

---

## E4 — Penegakan OIDC & Otorisasi Berbasis Role / QS-04 (Panel B & Catatan Operasional)

| Field | Isi |
|---|---|
| **Scope** | Autentikasi JWT OIDC Keycloak dan otorisasi role (`user`, `organizer`, `operator`, `admin`) pada endpoint bisnis dan admin. |
| **Owner** | Dibuat oleh: Damar Kusuma (Kelompok A04) · Direview oleh: Anggota Tim A04 |
| **Source / version** | `TicketingResource.java` (`@RolesAllowed`), Keycloak `26.8.1` realm `capstone`. |
| **Timestamp** | 2026-11-13 12:07–12:09 WIB |
| **Method** | (1) *Negative test*: `usera` (role `user`) memanggil `PUT /api/admin/ticket-types/1/quota` dan mencoba memakai JWT yang sudah kedaluwarsa. (2) *Positive test*: `panitia` (role `organizer`) mengubah kuota, dan `operator` memanggil `POST /api/checkin`. |
| **Observation** | `usera` ditolak `403 Forbidden` pada endpoint admin; token yang melewati `exp` (60 detik) ditolak `401 Unauthorized` oleh `OidcProvider`; `panitia` berhasil `200 OK` mengubah kuota menjadi `120`. |
| **Interpretation** | Membuktikan *Trust Boundary TB-2 (Application Zone)* ditegakkan di sisi backend melalui verifikasi token OIDC dan `@RolesAllowed`, bukan sekadar disembunyikan di UI. Catatan operasional: pada Keycloak 26.8.1, akun bawaan `realm-capstone.json` memerlukan kelengkapan atribut profil (`firstName`, `lastName`, `email`) agar tidak terkena `invalid_grant: Account is not fully set up`. |
| **Limitation** | Pengujian masih dalam mode *single-tenant* untuk satu event (Bela Negara Festival). |
| **Decision supported** | Mendukung desain kontrol akses pada **TB-2** dan penambahan role `organizer` untuk memisahkan wewenang Panitia dari Petugas Check-in (`operator`). |
