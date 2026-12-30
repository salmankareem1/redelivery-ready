package io.github.salmankareem1.redelivery.documents.reading;

import java.math.BigDecimal;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ReadingConfig {

    /** No network call happens here: the Anthropic client is created on the first read. */
    @Bean
    SheetReader sheetReader(@Value("${redelivery.reading.model}") String model,
                            @Value("${redelivery.reading.effort}") String effort) {
        return new ClaudeSheetReader(model, effort);
    }

    @Bean
    ExtractionValidator extractionValidator(@Value("${redelivery.reading.min-confidence}") BigDecimal minConfidence) {
        return new ExtractionValidator(minConfidence);
    }

    @Bean(destroyMethod = "close")
    ReadingExecutor readingExecutor() {
        return new ReadingExecutor(Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "document-reading");
            t.setDaemon(true);
            return t;
        }));
    }
}
