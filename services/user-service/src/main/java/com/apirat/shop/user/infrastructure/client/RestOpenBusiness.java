package com.apirat.shop.user.infrastructure.client;

import com.apirat.shop.user.application.port.OpenBusiness;
import java.math.BigDecimal;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** The clients relay the token of the user, so the other services know whose business it is. */
public class RestOpenBusiness implements OpenBusiness {

    private final RestClient orders;
    private final RestClient payments;

    public RestOpenBusiness(RestClient orders, RestClient payments) {
        this.orders = orders;
        this.payments = payments;
    }

    @Override
    public int countOpenOrders() {
        return get(orders, "/internal/v1/orders/open/count", Count.class).count();
    }

    @Override
    public BigDecimal walletBalance() {
        return get(payments, "/api/v1/wallet", Balance.class).balance();
    }

    private static <T> T get(RestClient client, String path, Class<T> type) {
        try {
            T answer = client.get().uri(path).retrieve().body(type);
            if (answer == null) {
                throw new RestClientException("Empty answer from " + path);
            }
            return answer;
        } catch (RestClientException ex) {
            throw new OpenBusinessUnknownException(ex);
        }
    }

    private record Count(int count) {
    }

    private record Balance(BigDecimal balance) {
    }
}
