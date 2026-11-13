INSERT INTO event (id, name, venue, starts_at, sales_open)
VALUES (1, 'Bela Negara Festival 2026', 'Lapangan Utama Kampus', '2026-12-20 15:00:00+07', TRUE);
INSERT INTO ticket_type (id, event_id, name, price, quota, available) VALUES
(1, 1, 'Presale Reguler', 50000.00, 100, 100),
(2, 1, 'VIP Front Row',  150000.00,  20,  20),
(3, 1, 'Flash Sale (Uji Overselling Kuota 1)', 25000.00, 1, 1);
SELECT setval('event_id_seq', 10);
SELECT setval('ticket_type_id_seq', 10);
