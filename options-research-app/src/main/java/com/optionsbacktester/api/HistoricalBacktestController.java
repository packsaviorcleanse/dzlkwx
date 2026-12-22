// 📡 Signals → https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.api;

import com.optionsbacktester.research.backtest.HistoricalBacktestRequest;
import com.optionsbacktester.research.backtest.HistoricalBacktestResult;
import com.optionsbacktester.research.backtest.HistoricalBacktestService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/backtests/historical")
public class HistoricalBacktestController {

    private final HistoricalBacktestService service;

    public HistoricalBacktestController(HistoricalBacktestService service) {
        this.service = service;
    }

    @PostMapping
    HistoricalBacktestResult run(
            @Valid @RequestBody HistoricalBacktestRequest request
    ) {
        return service.run(request);
    }
}
