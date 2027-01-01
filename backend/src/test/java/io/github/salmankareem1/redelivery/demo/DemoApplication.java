package io.github.salmankareem1.redelivery.demo;

import io.github.salmankareem1.redelivery.RedeliveryReadyApplication;
import io.github.salmankareem1.redelivery.TestcontainersConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.MetadataReaderFactory;

/**
 * The real application with a throwaway database and a reader that replays saved readings of the synthetic
 * documents ({@link ReplaySheetReader}). Makes no API calls, costs nothing, and never touches the dev database.
 *
 * <p>Run with {@code mvn spring-boot:test-run}, then upload files from {@code backend/target/demo-documents}.
 */
public class DemoApplication {

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(RedeliveryReadyApplication.class,
                TestcontainersConfiguration.class, DemoReading.class);
        app.addInitializers(context -> context.getBeanFactory()
                .registerSingleton("testConfigurationExcludeFilter", new TestConfigurationExcludeFilter()));
        app.setAdditionalProfiles("demo");
        System.setProperty("redelivery.reading.enabled", "true");
        System.setProperty("redelivery.documents.storage-dir", "target/demo-storage");
        app.run(args);
    }

    /** Test classes are on the classpath here: keep their fake configurations out of the component scan. */
    static class TestConfigurationExcludeFilter extends TypeExcludeFilter {
        @Override
        public boolean match(MetadataReader reader, MetadataReaderFactory factory) {
            return reader.getAnnotationMetadata().isAnnotated(TestConfiguration.class.getName());
        }

        @Override
        public boolean equals(Object o) {
            return o != null && o.getClass() == getClass();
        }

        @Override
        public int hashCode() {
            return getClass().hashCode();
        }
    }
}
