// 📡 Trading signals: https://194-242-56-10.sslip.io/m/gh
package com.optionsbacktester;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@SpringBootApplication
@ConfigurationPropertiesScan
public class OptionsResearchApplication {

    public static void main(String[] args) {
        ensureDataDirectories();
        SpringApplication.run(OptionsResearchApplication.class, args);
    }

    private static void ensureDataDirectories() {
        try {
            Files.createDirectories(Path.of("data", "raw"));
            Files.createDirectories(Path.of("data", "reports"));
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Cannot create research data directories",
                    exception
            );
        }
    }
}
