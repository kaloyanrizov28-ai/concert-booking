package payment.gateway;

import java.io.Serializable;

public record PaymentResult(boolean success, String reference, String failureReason) implements StartedPayment {
    public static PaymentResult success(String reference){
        return new PaymentResult(true,reference,null);
    }

    public static PaymentResult failure(String reason){
        return new PaymentResult(false,null,reason);
    }
}
