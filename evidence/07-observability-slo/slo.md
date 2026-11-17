# Definisi & Hasil Pengukuran SLI / SLO — Ticketing Bela Negara Festival (Kelompok A04)

| Indikator (SLI) | Cara Pengukuran / PromQL | Target SLO (Jendela Uji) | Hasil Aktual (2026-11-17) | Status |
|---|---|---|---|---|
| **Availability API** | Rasio request HTTP non-5xx terhadap total request:<br/>`100 * (1 - sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m])) / sum(rate(http_server_requests_seconds_count[5m])))` | **>= 99,0%** (Error Rate <= 1,0%) | **100,0%** (100/100 sukses, 0 error 5xx) | **TERCAPAI** |
| **Latency (p95)** | Persentil ke-95 waktu respons endpoint katalog & transaksi pemesanan (`/api/ticket-types`, `/api/orders`, `/sim/pay/{code}`) | **p95 <= 2.000 ms (2,0 detik)** | **p50 = 9,41 ms**<br/>**p95 = 175,04 ms**<br/>*(p99/max cold-start = 6.421,23 ms)* | **TERCAPAI** |
| **Integritas Transaksi Bisnis** | `ticketing_orders_total{result="created"}` vs `ticketing_payment_notifications_total{result="applied"}` dan tidak adanya duplikasi tiket | **0 overselling & 0 tiket duplikat** | **10 order created, 10 payment applied, 0 duplikasi** | **TERCAPAI** |
