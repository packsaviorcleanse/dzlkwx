package com.optionsbacktester.config;

import com.optionsbacktester.risk.RiskEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BacktestConfiguration {

    @Bean
    RiskEngine riskEngine() {
        return new RiskEngine();
    }
}
