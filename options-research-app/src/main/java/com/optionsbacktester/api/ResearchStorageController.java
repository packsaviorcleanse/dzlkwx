package com.optionsbacktester.api;

import com.optionsbacktester.research.ResearchStorageService;
import com.optionsbacktester.research.ResearchStorageStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/research/storage")
public class ResearchStorageController {

    private final ResearchStorageService storage;

    public ResearchStorageController(ResearchStorageService storage) {
        this.storage = storage;
    }

    @GetMapping
    public ResearchStorageStatus storage() {
        return storage.status();
    }
}
