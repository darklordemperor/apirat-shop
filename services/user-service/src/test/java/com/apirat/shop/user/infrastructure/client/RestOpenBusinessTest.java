package com.apirat.shop.user.infrastructure.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.apirat.shop.contracts.ContractSamples;
import com.apirat.shop.user.application.port.OpenBusiness.OpenBusinessUnknownException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class RestOpenBusinessTest {

    @Test
    void asksBothServicesAndNeverGuessesWhenOneFails() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://service");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        RestOpenBusiness openBusiness = new RestOpenBusiness(builder.build(), builder.build());
        server.expect(requestTo("http://service/internal/v1/orders/open/count"))
                .andRespond(withSuccess(ContractSamples.read("http/order-open-count"), MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://service/api/v1/wallet"))
                .andRespond(withSuccess(ContractSamples.read("http/payment-wallet"), MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://service/api/v1/wallet")).andRespond(withServerError());

        assertThat(openBusiness.countOpenOrders()).isEqualTo(2);
        assertThat(openBusiness.walletBalance()).isEqualByComparingTo("12.50");
        assertThatThrownBy(openBusiness::walletBalance).isInstanceOf(OpenBusinessUnknownException.class);
        server.verify();
    }
}
