package id.a04.ticketing;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.inject.Inject;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.jwt.JsonWebToken;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

@Path("/")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class TicketingResource {

    @Inject
    TicketingService service;

    @Inject
    SecurityIdentity identity;

    @Inject
    JsonWebToken jwt;

    public record CreateOrderRequest(long ticketTypeId, int quantity) {}
    public record CreateTicketTypeRequest(long eventId, String name, BigDecimal price, int quota) {}
    public record UpdateQuotaRequest(int quota) {}
    public record PaymentCallbackRequest(
            String order_id,
            String status_code,
            String gross_amount,
            String transaction_status,
            String transaction_id,
            String signature_key
    ) {}
    public record CheckinRequest(String qrToken) {}

    @GET
    @Path("/api/events")
    @PermitAll
    public List<Map<String, Object>> events() throws SQLException {
        return service.listEvents();
    }

    @GET
    @Path("/api/ticket-types")
    @PermitAll
    public List<Map<String, Object>> ticketTypes() throws SQLException {
        return service.listTicketTypes();
    }

    @POST
    @Path("/api/orders")
    @RolesAllowed({"user", "admin"})
    public Response createOrder(CreateOrderRequest req) throws SQLException {
        if (req == null) throw new WebApplicationException("Body required", Response.Status.BAD_REQUEST);
        String sub = currentSubject();
        String username = identity.getPrincipal().getName();
        Map<String, Object> created = service.createOrder(sub, username, "user", req.ticketTypeId(), req.quantity());
        return Response.status(Response.Status.CREATED).entity(created).build();
    }

    @GET
    @Path("/api/my/tickets")
    @RolesAllowed({"user", "admin"})
    public List<Map<String, Object>> myTickets() throws SQLException {
        return service.listMyTickets(currentSubject());
    }

    /**
     * Webhook / Callback Endpoint (TB-4 External Trust Boundary).
     * Tidak memakai session browser user, melainkan wajib memverifikasi signature SHA-512.
     */
    @POST
    @Path("/api/payments/notify")
    @PermitAll
    public Map<String, Object> paymentNotify(PaymentCallbackRequest req) throws SQLException {
        if (req == null) throw new WebApplicationException("Body required", Response.Status.BAD_REQUEST);
        return service.handlePaymentNotification(
                req.order_id(),
                req.status_code(),
                req.gross_amount(),
                req.transaction_status(),
                req.transaction_id(),
                req.signature_key()
        );
    }

    /**
     * Simulator Pembayaran Lokal (ADR-008):
     * Membentuk payload callback standar Midtrans lengkap dengan signature SHA-512 yang sah,
     * lalu memanggil handler notifikasi. Memungkinkan pengujian deterministik tanpa tunnel/ngrok.
     */
    @POST
    @Path("/sim/pay/{orderCode}")
    @PermitAll
    public Map<String, Object> simulatePayment(@PathParam("orderCode") String orderCode) throws SQLException {
        Map<String, Object> order = service.findOrderByCode(orderCode);
        String gross = String.valueOf(order.get("amount"));
        String statusCode = "200";
        String sig = service.signPayload(orderCode, statusCode, gross);
        return service.handlePaymentNotification(
                orderCode,
                statusCode,
                gross,
                "settlement",
                "SIM-TXN-" + orderCode,
                sig
        );
    }

    @POST
    @Path("/api/checkin")
    @RolesAllowed({"operator", "admin"})
    public Map<String, Object> checkin(CheckinRequest req) throws SQLException {
        if (req == null) throw new WebApplicationException("Body required", Response.Status.BAD_REQUEST);
        return service.checkinTicket(req.qrToken(), identity.getPrincipal().getName());
    }

    @POST
    @Path("/api/admin/ticket-types")
    @RolesAllowed({"organizer", "admin"})
    public Response createTicketType(CreateTicketTypeRequest req) throws SQLException {
        Map<String, Object> created = service.createTicketType(req.eventId(), req.name(), req.price(), req.quota());
        return Response.status(Response.Status.CREATED).entity(created).build();
    }

    @PUT
    @Path("/api/admin/ticket-types/{id}/quota")
    @RolesAllowed({"organizer", "admin"})
    public Map<String, Object> updateQuota(@PathParam("id") long id, UpdateQuotaRequest req) throws SQLException {
        return service.updateTicketQuota(id, req.quota());
    }

    @GET
    @Path("/api/reports/sales")
    @RolesAllowed({"organizer", "admin"})
    public Map<String, Object> salesReport() throws SQLException {
        return service.salesSummary();
    }

    private String currentSubject() {
        if (jwt != null && jwt.getSubject() != null) {
            return jwt.getSubject();
        }
        return identity.getPrincipal().getName();
    }
}
