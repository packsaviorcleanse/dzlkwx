// 📡 free trading signals — daily picks: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester.api;

import com.optionsbacktester.research.calendar.CboeSessionImportRequest;
import com.optionsbacktester.research.calendar.CboeSessionImportResult;
import com.optionsbacktester.research.calendar.CboeSessionImportService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/research/imports/cboe/sessions")
public class CboeSessionImportController {

    private final CboeSessionImportService importer;

    public CboeSessionImportController(CboeSessionImportService importer) {
        this.importer = importer;
    }

    @PostMapping
    CboeSessionImportResult importSessions(
            @RequestBody(required = false) CboeSessionImportRequest request
    ) {
        return importer.importSessions(request);
    }
}
