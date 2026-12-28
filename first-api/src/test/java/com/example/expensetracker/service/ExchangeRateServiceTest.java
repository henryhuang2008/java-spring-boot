package com.example.expensetracker.service;

import com.example.expensetracker.exception.ExchangeRateUnavailableException;
import com.example.expensetracker.exception.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.HttpMethod.GET;

class ExchangeRateServiceTest {
    private final RestClient.Builder builder = RestClient.builder().baseUrl("https://api.frankfurter.dev/v1");
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final ExchangeRateService service = new ExchangeRateService(builder.build());

    @Test
    void fetchesAndMapsLatestRate() {
        server.expect(once(), requestTo("https://api.frankfurter.dev/v1/latest?base=USD&symbols=EUR"))
                .andExpect(method(GET))
                .andRespond(withSuccess("""
                        {"amount":1.0,"base":"USD","date":"2026-12-22","rates":{"EUR":0.85}}
                        """, MediaType.APPLICATION_JSON));

        var rate = service.latest("usd", "eur");

        assertEquals("USD", rate.base());
        assertEquals("EUR", rate.target());
        assertEquals(LocalDate.of(2026, 12, 22), rate.date());
        assertEquals(0, new BigDecimal("0.85").compareTo(rate.rate()));
        server.verify();
    }

    @Test
    void rejectsInvalidCurrencyBeforeCallingProvider() {
        assertThrows(InvalidRequestException.class, () -> service.latest("US", "EUR"));
        assertThrows(InvalidRequestException.class, () -> service.latest("USD", "USD"));
        server.verify();
    }

    @Test
    void mapsProviderFailureToUnavailable() {
        server.expect(requestTo("https://api.frankfurter.dev/v1/latest?base=USD&symbols=EUR"))
                .andRespond(withServerError());

        assertThrows(ExchangeRateUnavailableException.class, () -> service.latest("USD", "EUR"));
        server.verify();
    }

    @Test
    void rejectsIncompleteProviderResponse() {
        server.expect(requestTo("https://api.frankfurter.dev/v1/latest?base=USD&symbols=EUR"))
                .andRespond(withSuccess("""
                        {"base":"USD","date":"2026-12-22","rates":{}}
                        """, MediaType.APPLICATION_JSON));

        assertThrows(ExchangeRateUnavailableException.class, () -> service.latest("USD", "EUR"));
        server.verify();
    }
}
