package id.a04.ticketing;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

@QuarkusTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class TicketingMilestone03Test {

    @Inject
    TicketingService service;

    /**
     * QS-02 — Pencegahan Overselling:
     * 20 request paralel memperebutkan TicketType #3 yang kuotanya hanya 1.
     * Harus tepat 1 yang berhasil dan 19 ditolak (SOLD_OUT), serta sisa available = 0.
     */
    @Test
    @Order(1)
    public void testQs02PreventOversellingUnderConcurrency() throws Exception {
        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger soldOut = new AtomicInteger();

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    start.await(5, TimeUnit.SECONDS);
                    service.createOrder("sub-race-" + idx, "user" + idx, "user", 3L, 1);
                    success.incrementAndGet();
                } catch (Exception e) {
                    soldOut.incrementAndGet();
                }
            }));
        }
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        for (Future<?> f : futures) f.get(10, TimeUnit.SECONDS);
        pool.shutdown();

        assertEquals(1, success.get(), "Hanya 1 pesanan yang boleh berhasil");
        assertEquals(19, soldOut.get(), "19 pesanan lainnya harus ditolak SOLD_OUT");
    }

    /**
     * QS-05 & QS-06 — Idempotency Callback Pembayaran (5x) & Anti-Double Check-in QR (2x paralel).
     */
    @Test
    @Order(2)
    public void testQs05PaymentIdempotencyAndQs06AtomicCheckin() throws Exception {
        Map<String, Object> order = service.createOrder("sub-usera", "usera", "user", 1L, 2);
        String orderCode = (String) order.get("orderCode");
        String gross = order.get("amount").toString();
        String sig = service.signPayload(orderCode, "200", gross);

        // Kirim callback sukses yang sama 5 kali berturut-turut
        for (int i = 1; i <= 5; i++) {
            Map<String, Object> res = service.handlePaymentNotification(
                    orderCode, "200", gross, "settlement", "TXN-" + orderCode, sig);
            assertEquals("PAID", res.get("orderStatus"));
            assertEquals(2, res.get("ticketsIssued"), "Jumlah tiket tidak boleh bertambah meski callback diulang 5x");
            assertEquals(i > 1, res.get("idempotentDuplicate"));
        }

        // Ambil QR token tiket pertama lalu uji 2 petugas memindai bersamaan (QS-06)
        List<Map<String, Object>> tickets = service.listMyTickets("sub-usera");
        assertEquals(2, tickets.size());
        String qrToken = (String) tickets.get(0).get("qrToken");

        AtomicInteger validScan = new AtomicInteger();
        AtomicInteger duplicateScan = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Future<?> f1 = pool.submit(() -> {
            try { start.await(); service.checkinTicket(qrToken, "operator-1"); validScan.incrementAndGet(); }
            catch (Exception e) { duplicateScan.incrementAndGet(); }
        });
        Future<?> f2 = pool.submit(() -> {
            try { start.await(); service.checkinTicket(qrToken, "operator-2"); validScan.incrementAndGet(); }
            catch (Exception e) { duplicateScan.incrementAndGet(); }
        });
        start.countDown();
        f1.get(5, TimeUnit.SECONDS);
        f2.get(5, TimeUnit.SECONDS);
        pool.shutdown();

        assertEquals(1, validScan.get(), "Hanya 1 scan QR yang boleh VALID");
        assertEquals(1, duplicateScan.get(), "Scan kedua harus ditolak TICKET_ALREADY_USED");
    }

    /**
     * QS-04 — Security / Role Authorization (Positive & Negative Test):
     * Pengunjung biasa (role "user") ditolak 403 saat mencoba mengubah kuota panitia.
     */
    @Test
    @Order(3)
    @TestSecurity(user = "usera", roles = {"user"})
    public void testQs04NegativeUserCannotModifyQuota() {
        given()
                .contentType("application/json")
                .body("{\"quota\":999}")
                .when().put("/api/admin/ticket-types/1/quota")
                .then().statusCode(403);
    }

    @Test
    @Order(4)
    @TestSecurity(user = "panitia", roles = {"organizer"})
    public void testQs04PositiveOrganizerCanModifyQuota() {
        given()
                .contentType("application/json")
                .body("{\"quota\":120}")
                .when().put("/api/admin/ticket-types/1/quota")
                .then().statusCode(200)
                .body("quota", equalTo(120));
    }
}
