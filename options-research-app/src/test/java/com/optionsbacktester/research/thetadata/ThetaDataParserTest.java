// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.research.thetadata;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class ThetaDataParserTest {

    @Test
    void parsesTheNestedContractAndDataShapeReturnedByV3() {
        ThetaDataParser parser = new ThetaDataParser(new ObjectMapper());
        String body = """
                {
                  "response": [{
                    "contract": {
                      "strike": 744.0,
                      "symbol": "XSP",
                      "expiration": "2026-08-03",
                      "right": "PUT"
                    },
                    "data": [{
                      "underlying_price": 749.81,
                      "delta": -0.1888,
                      "implied_vol": 0.1011,
                      "theta": -0.2946,
                      "iv_error": -0.0011,
                      "ask": 0.74,
                      "rho": -1.1776,
                      "bid": 0.71,
                      "underlying_timestamp": "2026-07-31T15:30:00.000",
                      "vega": 18.4394,
                      "timestamp": "2026-07-31T15:30:00.000"
                    }]
                  }]
                }
                """;

        var rows = parser.parse(body, "XSP");

        assertThat(rows).hasSize(1);
        var row = rows.get(0);
        assertThat(row.quoteTimestamp())
                .isEqualTo(Instant.parse("2026-07-31T19:30:00Z"));
        assertThat(row.bid()).isEqualTo(0.71);
        assertThat(row.ask()).isEqualTo(0.74);
        assertThat(row.delta()).isEqualTo(-0.1888);
        assertThat(row.impliedVolatility()).isEqualTo(0.1011);
        assertThat(row.underlyingPrice()).isEqualTo(749.81);
    }

    @Test
    void turnsNonFiniteProviderValuesIntoNull() {
        ThetaDataParser parser = new ThetaDataParser(new ObjectMapper());
        String body = """
                [{
                  "symbol":"XSP",
                  "expiration":"2026-08-03",
                  "strike":700,
                  "right":"put",
                  "timestamp":"2026-07-31T15:30:00.000",
                  "bid":"NaN",
                  "ask":0.05
                }]
                """;

        var row = parser.parse(body, "XSP").get(0);

        assertThat(row.bid()).isNull();
        assertThat(row.ask()).isEqualTo(0.05);
    }

    @Test
    void parsesAndFiltersTheExpirationCalendar() {
        ThetaDataParser parser = new ThetaDataParser(new ObjectMapper());
        String body = """
                {"response":[
                  {"symbol":"XSP","expiration":"2026-08-03"},
                  {"symbol":"SPXW","expiration":"2026-08-03"},
                  {"symbol":"XSP","expiration":"2026-08-04"}
                ]}
                """;

        assertThat(parser.parseExpirations(body, "XSP"))
                .containsExactlyInAnyOrder(
                        java.time.LocalDate.parse("2026-08-03"),
                        java.time.LocalDate.parse("2026-08-04"));
    }
}
