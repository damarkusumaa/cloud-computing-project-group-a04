package id.a04.ticketing;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.*;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@ApplicationScoped
public class TicketingService {

    @Inject
    DataSource dataSource;

    @Inject
    MeterRegistry meterRegistry;

    @ConfigProperty(name = "payment.server-key", defaultValue = "capstone-local-secret-key")
    String paymentServerKey;

    @ConfigProperty(name = "order.reservation-ttl", defaultValue = "PT15M")
    Duration reservationTtl;

    @ConfigProperty(name = "order.max-qty", defaultValue = "4")
    int maxQty;

    private final SecureRandom random = new SecureRandom();

    public List<Map<String, Object>> listEvents() throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT id, name, venue, starts_at, sales_open FROM event ORDER BY id");
             ResultSet rs = ps.executeQuery()) {
            List<Map<String, Object>> out = new ArrayList<>();
            while (rs.next()) {
                out.add(Map.of(
                        "id", rs.getLong("id"),
                        "name", rs.getString("name"),
                        "venue", rs.getString("venue"),
                        "startsAt", rs.getObject("starts_at", OffsetDateTime.class).toString(),
                        "salesOpen", rs.getBoolean("sales_open")
                ));
            }
            return out;
        }
    }

    public List<Map<String, Object>> listTicketTypes() throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT id, event_id, name, price, quota, available FROM ticket_type ORDER BY id");
             ResultSet rs = ps.executeQuery()) {
            List<Map<String, Object>> out = new ArrayList<>();
            while (rs.next()) {
                out.add(Map.of(
                        "id", rs.getLong("id"),
                        "eventId", rs.getLong("event_id"),
                        "name", rs.getString("name"),
                        "price", rs.getBigDecimal("price"),
                        "quota", rs.getInt("quota"),
                        "available", rs.getInt("available")
                ));
            }
            return out;
        }
    }

    @Transactional
    public Map<String, Object> createTicketType(long eventId, String name, BigDecimal price, int quota) throws SQLException {
        if (quota <= 0 || price == null || price.compareTo(BigDecimal.ZERO) < 0 || name == null || name.isBlank()) {
            throw new WebApplicationException("Invalid ticket type payload", Response.Status.BAD_REQUEST);
        }
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO ticket_type (event_id, name, price, quota, available) VALUES (?, ?, ?, ?, ?) RETURNING id")) {
            ps.setLong(1, eventId);
            ps.setString(2, name.trim());
            ps.setBigDecimal(3, price);
            ps.setInt(4, quota);
            ps.setInt(5, quota);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                long id = rs.getLong(1);
                return Map.of("id", id, "eventId", eventId, "name", name.trim(),
                        "price", price, "quota", quota, "available", quota);
            }
        }
    }

    @Transactional
    public Map<String, Object> updateTicketQuota(long ticketTypeId, int newQuota) throws SQLException {
        try (Connection c = dataSource.getConnection()) {
            int soldOrReserved;
            try (PreparedStatement ps = c.prepareStatement("SELECT quota - available FROM ticket_type WHERE id = ? FOR UPDATE")) {
                ps.setLong(1, ticketTypeId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new WebApplicationException("TicketType not found", Response.Status.NOT_FOUND);
                    soldOrReserved = rs.getInt(1);
                }
            }
            if (newQuota < soldOrReserved) {
                throw new WebApplicationException("New quota cannot be less than already allocated tickets (" + soldOrReserved + ")", Response.Status.CONFLICT);
            }
            int newAvailable = newQuota - soldOrReserved;
            try (PreparedStatement ps = c.prepareStatement("UPDATE ticket_type SET quota = ?, available = ? WHERE id = ?")) {
                ps.setInt(1, newQuota);
                ps.setInt(2, newAvailable);
                ps.setLong(3, ticketTypeId);
                ps.executeUpdate();
            }
            return Map.of("id", ticketTypeId, "quota", newQuota, "available", newAvailable);
        }
    }

    /**
     * QS-02 Anti-Overselling:
     * Mengurangi kuota secara atomik di dalam PostgreSQL memakai single conditional UPDATE.
     * Bila 20 request datang bersamaan untuk 1 kursi tersisa, row-level lock PostgreSQL
     * menjamin tepat 1 request mendapat updatedRows=1 dan 19 request lainnya mendapat 0 (409 SOLD_OUT).
     */
    @Transactional
    public Map<String, Object> createOrder(String subject, String username, String role, long ticketTypeId, int quantity) throws SQLException {
        if (quantity < 1 || quantity > maxQty) {
            meterRegistry.counter("ticketing_orders_total", Tags.of("result", "invalid_qty")).increment();
            throw new WebApplicationException("Quantity must be between 1 and " + maxQty, Response.Status.BAD_REQUEST);
        }
        try (Connection c = dataSource.getConnection()) {
            long userId = upsertUser(c, subject, username, role);

            BigDecimal price;
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE ticket_type SET available = available - ? WHERE id = ? AND available >= ? RETURNING price")) {
                ps.setInt(1, quantity);
                ps.setLong(2, ticketTypeId);
                ps.setInt(3, quantity);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        meterRegistry.counter("ticketing_orders_total", Tags.of("result", "sold_out")).increment();
                        throw new WebApplicationException(
                                Response.status(Response.Status.CONFLICT)
                                        .entity(Map.of("error", "SOLD_OUT", "message", "Kuota tiket tidak mencukupi"))
                                        .build());
                    }
                    price = rs.getBigDecimal(1);
                }
            }

            String code = "BNF-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
            BigDecimal amount = price.multiply(BigDecimal.valueOf(quantity));
            OffsetDateTime expiresAt = OffsetDateTime.now(ZoneOffset.UTC).plus(reservationTtl);

            long orderId;
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO orders (code, user_id, ticket_type_id, quantity, amount, status, expires_at) " +
                    "VALUES (?, ?, ?, ?, ?, 'PENDING_PAYMENT', ?) RETURNING id")) {
                ps.setString(1, code);
                ps.setLong(2, userId);
                ps.setLong(3, ticketTypeId);
                ps.setInt(4, quantity);
                ps.setBigDecimal(5, amount);
                ps.setObject(6, expiresAt);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    orderId = rs.getLong(1);
                }
            }

            meterRegistry.counter("ticketing_orders_total", Tags.of("result", "created")).increment();
            return Map.of(
                    "orderId", orderId,
                    "orderCode", code,
                    "ticketTypeId", ticketTypeId,
                    "quantity", quantity,
                    "amount", amount,
                    "status", "PENDING_PAYMENT",
                    "expiresAt", expiresAt.toString(),
                    "simulatorPayUrl", "/sim/pay/" + code
            );
        }
    }

    /**
     * QS-05 Payment Verification & Idempotency:
     * 1. Verifikasi signature SHA-512(order_code + status_code + gross_amount + server_key).
     * 2. Catat callback di payment_notification; bila notification_key sudah pernah diproses,
     *    kembalikan 200 OK dengan flag idempotentDuplicate=true tanpa menerbitkan tiket ulang.
     * 3. Transisi status order PENDING_PAYMENT -> PAID dilakukan secara atomik.
     */
    @Transactional
    public Map<String, Object> handlePaymentNotification(
            String orderCode, String statusCode, String grossAmount,
            String transactionStatus, String providerTxnId, String signatureKey) throws SQLException {

        String expectedSig = signPayload(orderCode, statusCode, grossAmount);
        if (signatureKey == null || !MessageDigest.isEqual(
                expectedSig.getBytes(StandardCharsets.UTF_8),
                signatureKey.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8))) {
            meterRegistry.counter("ticketing_payment_notifications_total", Tags.of("result", "invalid_signature")).increment();
            throw new WebApplicationException(
                    Response.status(Response.Status.FORBIDDEN)
                            .entity(Map.of("error", "INVALID_SIGNATURE", "message", "Signature callback tidak sah"))
                            .build());
        }

        String notifKey = providerTxnId + ":" + transactionStatus;
        try (Connection c = dataSource.getConnection()) {
            // Cek apakah order ada dan kunci barisnya
            long orderId;
            int qty;
            BigDecimal orderAmount;
            String currentStatus;
            OffsetDateTime expiresAt;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id, quantity, amount, status, expires_at FROM orders WHERE code = ? FOR UPDATE")) {
                ps.setString(1, orderCode);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw new WebApplicationException("Order not found", Response.Status.NOT_FOUND);
                    }
                    orderId = rs.getLong("id");
                    qty = rs.getInt("quantity");
                    orderAmount = rs.getBigDecimal("amount");
                    currentStatus = rs.getString("status");
                    expiresAt = rs.getObject("expires_at", OffsetDateTime.class);
                }
            }

            BigDecimal paidAmount = new BigDecimal(grossAmount);
            if (orderAmount.compareTo(paidAmount) != 0) {
                throw new WebApplicationException("Gross amount mismatch", Response.Status.BAD_REQUEST);
            }

            // Jika order sudah PAID atau callback yang sama dikirim ulang -> idempotent no-op
            if ("PAID".equals(currentStatus)) {
                recordNotification(c, notifKey, orderCode, transactionStatus, "DUPLICATE_IGNORED");
                meterRegistry.counter("ticketing_payment_notifications_total", Tags.of("result", "duplicate")).increment();
                return Map.of(
                        "orderCode", orderCode,
                        "orderStatus", "PAID",
                        "idempotentDuplicate", true,
                        "ticketsIssued", countTickets(c, orderId)
                );
            }

            if ("settlement".equalsIgnoreCase(transactionStatus) || "capture".equalsIgnoreCase(transactionStatus)) {
                // Kasus pembayaran terlambat setelah reservasi kedaluwarsa (aturan bisnis dokumen A04 hal. 4)
                if ("EXPIRED".equals(currentStatus) || OffsetDateTime.now(ZoneOffset.UTC).isAfter(expiresAt)) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "UPDATE orders SET status = 'LATE_PAYMENT_REVIEW' WHERE id = ?")) {
                        ps.setLong(1, orderId);
                        ps.executeUpdate();
                    }
                    recordNotification(c, notifKey, orderCode, transactionStatus, "LATE_PAYMENT_REVIEW");
                    meterRegistry.counter("ticketing_payment_notifications_total", Tags.of("result", "late_review")).increment();
                    return Map.of("orderCode", orderCode, "orderStatus", "LATE_PAYMENT_REVIEW", "idempotentDuplicate", false);
                }

                // Transisi sah PENDING_PAYMENT -> PAID
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE orders SET status = 'PAID', paid_at = now() WHERE id = ? AND status = 'PENDING_PAYMENT'")) {
                    ps.setLong(1, orderId);
                    ps.executeUpdate();
                }

                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO payment (order_id, provider, provider_txn_id, amount, status) " +
                        "VALUES (?, 'simulator', ?, ?, 'SETTLED') ON CONFLICT (order_id) DO NOTHING")) {
                    ps.setLong(1, orderId);
                    ps.setString(2, providerTxnId);
                    ps.setBigDecimal(3, paidAmount);
                    ps.executeUpdate();
                }

                // Terbitkan tiket sesuai quantity (constraint UNIQUE(order_id, seq) menjamin tidak pernah dobel)
                for (int seq = 1; seq <= qty; seq++) {
                    String qrToken = generateQrToken();
                    String tokenHash = sha256Hex(qrToken);
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO ticket (order_id, seq, qr_token, token_hash, status) " +
                            "VALUES (?, ?, ?, ?, 'VALID') ON CONFLICT (order_id, seq) DO NOTHING")) {
                        ps.setLong(1, orderId);
                        ps.setInt(2, seq);
                        ps.setString(3, qrToken);
                        ps.setString(4, tokenHash);
                        ps.executeUpdate();
                    }
                }

                recordNotification(c, notifKey, orderCode, transactionStatus, "APPLIED_PAID");
                meterRegistry.counter("ticketing_payment_notifications_total", Tags.of("result", "applied")).increment();
                return Map.of(
                        "orderCode", orderCode,
                        "orderStatus", "PAID",
                        "idempotentDuplicate", false,
                        "ticketsIssued", countTickets(c, orderId)
                );
            }

            recordNotification(c, notifKey, orderCode, transactionStatus, "IGNORED_STATUS");
            return Map.of("orderCode", orderCode, "orderStatus", currentStatus, "idempotentDuplicate", false);
        }
    }

    /**
     * QS-06 Check-in Integrity:
     * Validasi QR token secara atomik. Bila 2 petugas memindai QR yang sama secara bersamaan,
     * hanya 1 yang mendapat updatedRows=1 (200 VALID), sedangkan yang kedua mendapat 0 (409 ALREADY_USED).
     */
    @Transactional
    public Map<String, Object> checkinTicket(String qrToken, String officerUsername) throws SQLException {
        if (qrToken == null || qrToken.isBlank()) {
            throw new WebApplicationException("qrToken is required", Response.Status.BAD_REQUEST);
        }
        String tokenHash = sha256Hex(qrToken.trim());
        try (Connection c = dataSource.getConnection()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE ticket SET status = 'USED', used_at = now(), used_by = ? " +
                    "WHERE token_hash = ? AND status = 'VALID' RETURNING id, order_id, seq")) {
                ps.setString(1, officerUsername);
                ps.setString(2, tokenHash);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        meterRegistry.counter("ticketing_checkin_total", Tags.of("result", "valid")).increment();
                        return Map.of(
                                "result", "CHECKIN_VALID",
                                "ticketId", rs.getLong("id"),
                                "orderId", rs.getLong("order_id"),
                                "seq", rs.getInt("seq"),
                                "checkedInBy", officerUsername
                        );
                    }
                }
            }

            // Jika gagal update, periksa apakah karena sudah dipakai atau token tidak terdaftar
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT status, used_at, used_by FROM ticket WHERE token_hash = ?")) {
                ps.setString(1, tokenHash);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        meterRegistry.counter("ticketing_checkin_total", Tags.of("result", "already_used")).increment();
                        throw new WebApplicationException(
                                Response.status(Response.Status.CONFLICT)
                                        .entity(Map.of(
                                                "error", "TICKET_ALREADY_USED",
                                                "usedAt", String.valueOf(rs.getObject("used_at")),
                                                "usedBy", String.valueOf(rs.getString("used_by"))
                                        )).build());
                    }
                }
            }

            meterRegistry.counter("ticketing_checkin_total", Tags.of("result", "not_found")).increment();
            throw new WebApplicationException(
                    Response.status(Response.Status.NOT_FOUND)
                            .entity(Map.of("error", "TICKET_NOT_FOUND"))
                            .build());
        }
    }

    public List<Map<String, Object>> listMyTickets(String subject) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT t.id, t.seq, t.qr_token, t.status, t.used_at, o.code AS order_code, tt.name AS ticket_type " +
                     "FROM ticket t " +
                     "JOIN orders o ON o.id = t.order_id " +
                     "JOIN app_user u ON u.id = o.user_id " +
                     "JOIN ticket_type tt ON tt.id = o.ticket_type_id " +
                     "WHERE u.subject = ? ORDER BY t.id")) {
            ps.setString(1, subject);
            try (ResultSet rs = ps.executeQuery()) {
                List<Map<String, Object>> out = new ArrayList<>();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("ticketId", rs.getLong("id"));
                    row.put("orderCode", rs.getString("order_code"));
                    row.put("ticketType", rs.getString("ticket_type"));
                    row.put("seq", rs.getInt("seq"));
                    row.put("qrToken", rs.getString("qr_token"));
                    row.put("status", rs.getString("status"));
                    row.put("usedAt", rs.getObject("used_at") != null ? rs.getObject("used_at").toString() : null);
                    out.add(row);
                }
                return out;
            }
        }
    }

    public Map<String, Object> salesSummary() throws SQLException {
        try (Connection c = dataSource.getConnection()) {
            Map<String, Integer> ordersByStatus = new LinkedHashMap<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT status, count(*) FROM orders GROUP BY status");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) ordersByStatus.put(rs.getString(1), rs.getInt(2));
            }
            BigDecimal revenue = BigDecimal.ZERO;
            try (PreparedStatement ps = c.prepareStatement("SELECT COALESCE(SUM(amount),0) FROM orders WHERE status = 'PAID'");
                 ResultSet rs = ps.executeQuery()) {
                if (rs.next()) revenue = rs.getBigDecimal(1);
            }
            int validTickets = 0, usedTickets = 0;
            try (PreparedStatement ps = c.prepareStatement("SELECT status, count(*) FROM ticket GROUP BY status");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if ("VALID".equals(rs.getString(1))) validTickets = rs.getInt(2);
                    if ("USED".equals(rs.getString(1))) usedTickets = rs.getInt(2);
                }
            }
            return Map.of(
                    "ordersByStatus", ordersByStatus,
                    "paidRevenue", revenue,
                    "ticketsValid", validTickets,
                    "ticketsCheckedIn", usedTickets,
                    "ticketTypes", listTicketTypes()
            );
        }
    }

    @Scheduled(every = "60s")
    @Transactional
    public void expireOverdueOrders() throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "WITH expired AS (" +
                     "  UPDATE orders SET status = 'EXPIRED' " +
                     "  WHERE status = 'PENDING_PAYMENT' AND expires_at < now() " +
                     "  RETURNING ticket_type_id, quantity" +
                     "), agg AS (" +
                     "  SELECT ticket_type_id, SUM(quantity) AS qty FROM expired GROUP BY ticket_type_id" +
                     ") " +
                     "UPDATE ticket_type tt SET available = tt.available + agg.qty " +
                     "FROM agg WHERE tt.id = agg.ticket_type_id")) {
            ps.executeUpdate();
        }
    }

    public String signPayload(String orderCode, String statusCode, String grossAmount) {
        return sha512Hex(orderCode + statusCode + grossAmount + paymentServerKey);
    }

    public Map<String, Object> findOrderByCode(String orderCode) throws SQLException {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement(
                     "SELECT id, code, ticket_type_id, quantity, amount, status, expires_at FROM orders WHERE code = ?")) {
            ps.setString(1, orderCode);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new WebApplicationException("Order not found", Response.Status.NOT_FOUND);
                return Map.of(
                        "orderId", rs.getLong("id"),
                        "orderCode", rs.getString("code"),
                        "ticketTypeId", rs.getLong("ticket_type_id"),
                        "quantity", rs.getInt("quantity"),
                        "amount", rs.getBigDecimal("amount").toPlainString(),
                        "status", rs.getString("status"),
                        "expiresAt", rs.getObject("expires_at", OffsetDateTime.class).toString()
                );
            }
        }
    }

    private long upsertUser(Connection c, String subject, String username, String role) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO app_user (subject, username, role_name) VALUES (?, ?, ?) " +
                "ON CONFLICT (subject) DO UPDATE SET username = EXCLUDED.username " +
                "RETURNING id")) {
            ps.setString(1, subject);
            ps.setString(2, username);
            ps.setString(3, role);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private void recordNotification(Connection c, String key, String orderCode, String rawStatus, String outcome) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO payment_notification (provider, notification_key, order_code, raw_status, outcome) " +
                "VALUES ('simulator', ?, ?, ?, ?) " +
                "ON CONFLICT (provider, notification_key) DO NOTHING")) {
            ps.setString(1, key + ":" + UUID.randomUUID());
            ps.setString(2, orderCode);
            ps.setString(3, rawStatus);
            ps.setString(4, outcome);
            ps.executeUpdate();
        }
    }

    private int countTickets(Connection c, long orderId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT count(*) FROM ticket WHERE order_id = ?")) {
            ps.setLong(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private String generateQrToken() {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        return "TKT-" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String sha256Hex(String input) {
        return digestHex("SHA-256", input);
    }

    public static String sha512Hex(String input) {
        return digestHex("SHA-512", input);
    }

    private static String digestHex(String alg, String input) {
        try {
            MessageDigest md = MessageDigest.getInstance(alg);
            byte[] d = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
