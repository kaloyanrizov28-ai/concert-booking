package payment.stripe;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StripePropertiesTest {

    private static StripeProperties properties(String key, String webhookSecret, Duration ttl) {
        return new StripeProperties(key, webhookSecret, "http://localhost/ok", "http://localhost/cancel", ttl);
    }

    @Test
    void validTestModeSettings_areAccepted() {
        assertThatCode(() -> properties("sk_test_x", "whsec_x", Duration.ofMinutes(32)).validate())
                .doesNotThrowAnyException();
    }

    @Test
    void liveKey_isRejectedWithoutPrintingIt() {
        assertThatThrownBy(() -> properties("sk_live_x", "whsec_x", Duration.ofMinutes(32)).validate())
                .hasMessageContaining("test mode").hasMessageNotContaining("sk_live_x");
    }

    @Test
    void missingWebhookSecret_isRejected() {
        assertThatThrownBy(() -> properties("sk_test_x", "", Duration.ofMinutes(32)).validate())
                .hasMessageContaining("STRIPE_WEBHOOK_SECRET");
    }

    @Test
    void ttlOutsideStripesRange_isRejected() {
        assertThatThrownBy(() -> properties("sk_test_x", "whsec_x", Duration.ofMinutes(30)).validate())
                .hasMessageContaining("session-ttl");
        assertThatThrownBy(() -> properties("sk_test_x", "whsec_x", Duration.ofHours(25)).validate())
                .hasMessageContaining("session-ttl");
    }

    @Test
    void toString_hidesTheSecrets() {
        assertThat(properties("sk_test_x", "whsec_x", Duration.ofMinutes(32)).toString())
                .doesNotContain("sk_test_x", "whsec_x");
    }
}
