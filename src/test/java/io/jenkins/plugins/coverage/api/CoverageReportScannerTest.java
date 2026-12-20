package io.jenkins.plugins.coverage.api;

import static org.assertj.core.api.Assertions.*;

import edu.hm.hafner.coverage.CoverageParser.ParsingException;
import edu.hm.hafner.coverage.CoverageParser.ProcessingMode;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.registry.ParserRegistry.CoverageParserType;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests the class {@link CoverageReportScanner}.
 *
 * @author Ullrich Hafner
 */
class CoverageReportScannerTest {
    private static final String PATTERN = "**/metrics.xml";

    @Test
    void shouldParseMetricsReports(@TempDir final Path workspace) throws IOException {
        copyResource("metrics.xml", workspace.resolve("module/target/metrics.xml"));

        var result = createScanner(ProcessingMode.FAIL_FAST).invoke(workspace.toFile(), null);

        assertThat(result.hasErrors()).isFalse();
        assertThat(result.getResults()).singleElement().satisfies(tree -> {
            assertThat(tree.getAllFileNodes()).isNotEmpty();
            assertThat(tree.getValue(Metric.NCSS)).isPresent();
        });
        assertThat(result.getLog().getInfoMessages())
                .anySatisfy(message -> assertThat(message)
                        .startsWith("Successfully parsed file '")
                        .endsWith("module/target/metrics.xml'"));
    }

    @Test
    void shouldAbortOnFilesThatCannotBeParsed(@TempDir final Path workspace) throws IOException {
        Files.writeString(workspace.resolve("metrics.xml"), "<metrics", StandardCharsets.UTF_8);

        var scanner = createScanner(ProcessingMode.IGNORE_ERRORS);

        assertThatThrownBy(() -> scanner.invoke(workspace.toFile(), null)).isInstanceOf(ParsingException.class);
    }

    @Test
    void shouldReportMissingFiles(@TempDir final Path workspace) {
        var result = createScanner(ProcessingMode.FAIL_FAST).invoke(workspace.toFile(), null);

        assertThat(result.getResults()).isEmpty();
        assertThat(result.hasErrors()).isTrue();
    }

    private CoverageReportScanner createScanner(final ProcessingMode processingMode) {
        return new CoverageReportScanner(
                CoverageParserType.METRICS, PATTERN, StandardCharsets.UTF_8.name(), false, processingMode);
    }

    private void copyResource(final String name, final Path target) throws IOException {
        Files.createDirectories(target.getParent());
        try (InputStream stream = Objects.requireNonNull(CoverageReportScannerTest.class.getResourceAsStream(name))) {
            Files.copy(stream, target);
        }
    }
}
