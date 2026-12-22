// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.api;

import com.optionsbacktester.research.thetadata.ThetaDataClient;
import com.optionsbacktester.research.thetadata.ThetaDataProperties;
import com.optionsbacktester.research.thetadata.ThetaHistoricalImportRequest;
import com.optionsbacktester.research.thetadata.ThetaHistoricalImportResult;
import com.optionsbacktester.research.thetadata.ThetaHistoricalImportService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/research/imports/thetadata")
public class ThetaDataImportController {

    private final ThetaHistoricalImportService history;
    private final ThetaDataClient client;
    private final ThetaDataProperties properties;

    public ThetaDataImportController(
            ThetaHistoricalImportService history,
            ThetaDataClient client,
            ThetaDataProperties properties
    ) {
        this.history = history;
        this.client = client;
        this.properties = properties;
    }

    @GetMapping("/status")
    Map<String, Object> status() {
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("provider", "THETADATA");
        status.put("terminalReachable", client.terminalReachable());
        status.put("baseUrl", properties.baseUrl().toString());
        status.put("requiredOptionsTier", "STANDARD_OR_PRO");
        status.put("endpoint", ThetaDataClient.HISTORY_ENDPOINT);
        status.put("defaultUnderlying", properties.defaultUnderlying());
        status.put("minimumDte", properties.minimumDte());
        status.put("maximumDte", properties.maximumDte());
        status.put("strikeRange", properties.strikeRange());
        status.put("right", properties.right());
        status.put("supportedRights", List.of("put", "call"));
        status.put("historicalInterval", properties.historicalInterval());
        status.put("historicalStartTime",
                properties.historicalStartTime().toString());
        status.put("historicalEndTime",
                properties.historicalEndTime().toString());
        status.put("maximumImportCalendarDays",
                properties.maximumImportCalendarDays());
        status.put("maximumConcurrentRequests",
                properties.maximumConcurrentRequests());
        status.put("databaseBatchSize", properties.databaseBatchSize());
        status.put("archiveRawResponses",
                properties.archiveRawResponses());
        return status;
    }

    @PostMapping("/history")
    ThetaHistoricalImportResult importHistory(
            @RequestBody ThetaHistoricalImportRequest request
    ) {
        return history.importRange(request);
    }
}
