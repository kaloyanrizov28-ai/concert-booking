package payment.stripe;

import com.stripe.net.Webhook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import payment.PaymentService;

import java.time.Instant;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The HTTP side: signatures, and which event leads to which call. The effects are in StripeCheckoutIntegrationTest. */
@WebMvcTest(controllers = StripeWebhookController.class, properties = {
        "payment.provider=stripe",
        "payment.stripe.webhook-secret=" + StripeWebhookControllerTest.SECRET
})
@Import(StripeWebhookParser.class)
@EnableConfigurationProperties(StripeProperties.class)
class StripeWebhookControllerTest {
    static final String SECRET = "whsec_unit_test";

    // The odd spacing and the non-ASCII name would not survive parsing and rewriting the JSON.
    private static final String COMPLETED = """
            {"id": "evt_1",   "object": "event", "api_version": "2020-08-27",
              "type": "checkout.session.completed",
              "data": {"object": {"id": "cs_1", "object": "checkout.session", "payment_intent": "pi_1",
                "payment_status": "paid", "amount_total": 5000, "currency": "eur",
                "metadata": {"name": "Калоян"}}}}
            """;

    @Autowired private MockMvc mockMvc;
    @MockitoBean private PaymentService paymentService;

    static String sign(String payload, String secret, Instant at) throws Exception {
        return Webhook.Signature.generateSignatureHeader(payload, secret, at.getEpochSecond());
    }

    private void send(String payload, String signature, int expectedStatus) throws Exception {
        mockMvc.perform(post("/webhooks/stripe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload)
                        .header("Stripe-Signature", signature))
                .andExpect(status().is(expectedStatus));
    }

    private void sendSigned(String payload) throws Exception {
        send(payload, sign(payload, SECRET, Instant.now()), 200);
    }

    @ParameterizedTest
    @CsvSource({"checkout.session.completed", "checkout.session.async_payment_succeeded"})
    void paidSession_isPassedOn(String type) throws Exception {
        sendSigned(COMPLETED.replace("checkout.session.completed", type));

        verify(paymentService).checkoutPaid("cs_1", "pi_1");
    }

    @Test
    void completedButUnpaidSession_waitsForTheAsyncEvent() throws Exception {
        sendSigned(COMPLETED.replace("\"paid\"", "\"unpaid\""));

        verifyNoInteractions(paymentService);
    }

    @ParameterizedTest
    @CsvSource({
            "checkout.session.expired, Checkout expired",
            "checkout.session.async_payment_failed, Payment failed"
    })
    void unsuccessfulSession_isPassedOn(String type, String reason) throws Exception {
        sendSigned(COMPLETED.replace("checkout.session.completed", type).replace("\"paid\"", "\"unpaid\""));

        verify(paymentService).checkoutFailed("cs_1", reason);
    }

    @Test
    void otherEventType_isAcknowledgedAndIgnored() throws Exception {
        sendSigned("""
                {"id": "evt_2", "object": "event", "type": "charge.succeeded",
                 "data": {"object": {"id": "ch_1", "object": "charge"}}}
                """);

        verifyNoInteractions(paymentService);
    }

    @Test
    void changedBody_isRejected() throws Exception {
        send(COMPLETED.replace("5000", "1"), sign(COMPLETED, SECRET, Instant.now()), 400);

        verifyNoInteractions(paymentService);
    }

    @Test
    void wrongSecret_isRejected() throws Exception {
        send(COMPLETED, sign(COMPLETED, "whsec_other", Instant.now()), 400);

        verifyNoInteractions(paymentService);
    }

    @Test
    void oldSignature_isRejected() throws Exception {
        send(COMPLETED, sign(COMPLETED, SECRET, Instant.now().minusSeconds(600)), 400);

        verifyNoInteractions(paymentService);
    }

    @Test
    void bodyThatIsNotJson_isRejected() throws Exception {
        send("not json", "t=1,v1=abc", 400);
    }

    @Test
    void missingSignature_isRejected() throws Exception {
        mockMvc.perform(post("/webhooks/stripe").contentType(MediaType.APPLICATION_JSON).content(COMPLETED))
                .andExpect(status().isBadRequest());
    }
}
