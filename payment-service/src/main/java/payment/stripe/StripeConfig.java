package payment.stripe;

import com.stripe.StripeClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "payment.provider", havingValue = "stripe")
public class StripeConfig {

    @Bean
    public StripeClient stripeClient(StripeProperties properties) {
        properties.validate();
        // Worst case about 50 seconds per call, which stays inside StripeProperties.RETRY_WINDOW.
        return StripeClient.builder()
                .setApiKey(properties.secretKey())
                .setConnectTimeout(5_000)
                .setReadTimeout(20_000)
                .setMaxNetworkRetries(1)
                .build();
    }
}
