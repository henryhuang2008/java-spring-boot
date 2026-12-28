package com.example.expensetracker.service;

import com.example.expensetracker.dto.ExchangeRateResponse;
import com.example.expensetracker.exception.ExchangeRateUnavailableException;
import com.example.expensetracker.exception.InvalidRequestException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
public class ExchangeRateService {
    private final RestClient client;

    public ExchangeRateService(RestClient exchangeRateRestClient) {
        this.client = exchangeRateRestClient;
    }

    public ExchangeRateResponse latest(String base, String target) {
        String baseCode = currencyCode(base);
        String targetCode = currencyCode(target);
        if (baseCode.equals(targetCode)) {
            throw new InvalidRequestException("Base and target currencies must differ.");
        }

        FrankfurterResponse response;
        try {
            response = client.get()
                    .uri(uri -> uri.path("/latest")
                            .queryParam("base", baseCode)
                            .queryParam("symbols", targetCode)
                            .build())
                    .retrieve()
                    .body(FrankfurterResponse.class);
        } catch (RestClientException exception) {
            throw new ExchangeRateUnavailableException();
        }
        if (response == null || !baseCode.equals(response.base()) || response.date() == null
                || response.rates() == null || response.rates().get(targetCode) == null
                || response.rates().get(targetCode).signum() <= 0) {
            throw new ExchangeRateUnavailableException();
        }
        return new ExchangeRateResponse(baseCode, targetCode, response.date(), response.rates().get(targetCode));
    }

    private static String currencyCode(String value) {
        if (value == null || !value.matches("[A-Za-z]{3}")) {
            throw new InvalidRequestException("Currency must be a three-letter ISO 4217 code.");
        }
        String code = value.toUpperCase(Locale.ROOT);
        try {
            Currency.getInstance(code);
        } catch (IllegalArgumentException exception) {
            throw new InvalidRequestException("Currency must be a valid ISO 4217 code.");
        }
        return code;
    }

    private record FrankfurterResponse(String base, LocalDate date, Map<String, BigDecimal> rates) {}
}
