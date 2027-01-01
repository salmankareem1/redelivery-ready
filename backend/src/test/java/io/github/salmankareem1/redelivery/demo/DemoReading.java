package io.github.salmankareem1.redelivery.demo;

import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocumentGenerator;
import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocumentGenerator.Generated;
import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocuments;
import io.github.salmankareem1.redelivery.parts.LlpLimitRepository;
import io.github.salmankareem1.redelivery.parts.LlpRecordRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionTemplate;

@TestConfiguration(proxyBeanMethods = false)
class DemoReading {

    static final Path DOCUMENTS = Path.of("target", "demo-documents");

    @Bean
    @Primary
    ReplaySheetReader replaySheetReader() {
        return new ReplaySheetReader();
    }

    /** Writes the documents to upload, and tells the reader which saved answer belongs to which file. */
    @Bean
    ApplicationRunner demoDocuments(ReplaySheetReader reader, LlpStatusSheetRepository sheets,
                                    LlpRecordRepository records, LlpLimitRepository limits,
                                    TransactionTemplate tx) {
        return args -> {
            List<Generated> documents = tx.execute(s -> {
                try {
                    return SyntheticDocuments.fromSeed(sheets, records, limits);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            SyntheticDocumentGenerator.write(documents, DOCUMENTS);
            documents.forEach(reader::know);
            System.out.println("DEMO: saved readings, no API calls. Upload files from "
                    + DOCUMENTS.toAbsolutePath().normalize());
        };
    }
}
