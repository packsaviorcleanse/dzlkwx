package com.optionsbacktester.api;

import com.optionsbacktester.research.vix.CboeVixImportRequest;
import com.optionsbacktester.research.vix.CboeVixImportResult;
import com.optionsbacktester.research.vix.CboeVixImportService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/research/imports/cboe/vix")
public class CboeVixImportController {

    private final CboeVixImportService importer;

    public CboeVixImportController(CboeVixImportService importer) {
        this.importer = importer;
    }

    @PostMapping
    CboeVixImportResult importHistory(
            @RequestBody(required = false) CboeVixImportRequest request
    ) {
        return importer.importHistory(request);
    }
}
