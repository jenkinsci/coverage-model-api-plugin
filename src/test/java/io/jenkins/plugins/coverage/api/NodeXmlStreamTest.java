package io.jenkins.plugins.coverage.api;

import static edu.hm.hafner.coverage.Metric.BRANCH;
import static edu.hm.hafner.coverage.Metric.INSTRUCTION;
import static edu.hm.hafner.coverage.Metric.LINE;
import static edu.hm.hafner.coverage.Metric.LOC;
import static edu.hm.hafner.coverage.Metric.METHOD;
import static java.util.Map.entry;
import static org.xmlunit.assertj.XmlAssert.assertThat;

import edu.hm.hafner.coverage.ChangeSet;
import edu.hm.hafner.coverage.Difference;
import edu.hm.hafner.coverage.LineCounters;
import edu.hm.hafner.coverage.Metric;
import edu.hm.hafner.coverage.Node;
import edu.hm.hafner.coverage.Value;
import edu.hm.hafner.coverage.parser.JacocoParser;
import edu.hm.hafner.util.FilteredLog;
import io.jenkins.plugins.coverage.api.NodeXmlStream.IntegerLineMapConverter;
import io.jenkins.plugins.coverage.api.NodeXmlStream.IntegerSetConverter;
import io.jenkins.plugins.coverage.api.NodeXmlStream.MetricFractionMapConverter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.NavigableMap;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junitpioneer.jupiter.Issue;
import org.xmlunit.builder.Input;

/**
 * Tests the class {@link NodeXmlStream}.
 *
 * @author Ullrich Hafner
 */
class NodeXmlStreamTest {
    private static final String EMPTY = "[]";

    private Node createSerializable() {
        return parseJacocoReport("jacoco-codingstyle.xml");
    }

    private Node parseJacocoReport(final String fileName) {
        return new JacocoParser()
                .parse(
                        new InputStreamReader(
                                Objects.requireNonNull(NodeXmlStreamTest.class.getResourceAsStream(fileName)),
                                StandardCharsets.UTF_8),
                        fileName,
                        new FilteredLog("Errors"));
    }

    @Test
    void shouldSaveAndRestoreTree(@TempDir final Path tempDir) {
        Path saved = tempDir.resolve("tree.xml");
        Node convertedNode = createSerializable();

        var xmlStream = new NodeXmlStream();
        xmlStream.write(saved, convertedNode);
        Node restored = xmlStream.read(saved);

        Assertions.assertThat(restored).usingRecursiveComparison().isEqualTo(convertedNode);

        var xml = Input.from(saved);
        assertThat(xml)
                .nodesByXPath("//file[./name = 'TreeStringBuilder.java']/values/*")
                .hasSize(4)
                .extractingText()
                .containsExactly("INSTRUCTION: 229/233", "BRANCH: 17/18", "LINE: 51/53", "CYCLOMATIC_COMPLEXITY: 23");
        assertThat(xml)
                .nodesByXPath("//file[./name = 'TreeStringBuilder.java']/lineCounters/covered")
                .hasSize(1)
                .extractingText()
                .containsExactly(
                        "[19: 1, 20: 1, 31: 1, 43: 1, 50: 1, 51: 1, 54: 1, 57: 1, 61: 0, 62: 0, 70: 1, 72: 1, 73: 1, 74: 1, 85: 2, 86: 1, 89: 1, 90: 2, 91: 1, 92: 2, 93: 2, 95: 1, 96: 1, 97: 1, 100: 1, 101: 1, 103: 1, 106: 1, 109: 1, 112: 1, 113: 1, 114: 1, 115: 1, 117: 1, 125: 2, 126: 1, 128: 1, 140: 1, 142: 1, 143: 1, 144: 1, 146: 1, 160: 1, 162: 2, 163: 2, 164: 1, 167: 1, 177: 1, 178: 2, 179: 1, 180: 1, 181: 1, 184: 1]");
        assertThat(xml)
                .nodesByXPath("//file[./name = 'TreeStringBuilder.java']/lineCounters/missed")
                .hasSize(1)
                .extractingText()
                .containsExactly(
                        "[19: 0, 20: 0, 31: 0, 43: 0, 50: 0, 51: 0, 54: 0, 57: 0, 61: 1, 62: 1, 70: 0, 72: 0, 73: 0, 74: 0, 85: 0, 86: 0, 89: 0, 90: 0, 91: 0, 92: 0, 93: 0, 95: 0, 96: 0, 97: 0, 100: 0, 101: 0, 103: 0, 106: 0, 109: 0, 112: 0, 113: 1, 114: 0, 115: 0, 117: 0, 125: 0, 126: 0, 128: 0, 140: 0, 142: 0, 143: 0, 144: 0, 146: 0, 160: 0, 162: 0, 163: 0, 164: 0, 167: 0, 177: 0, 178: 0, 179: 0, 180: 0, 181: 0, 184: 0]");
    }

    /**
     * Verifies that trees that have been stored before the line counters of a file have been moved into
     * {@link LineCounters} can still be read: the counters have been stored in the fields {@code coveredPerLine} and
     * {@code missedPerLine} of the file.
     *
     * @param tempDir
     *         the folder for the stored tree
     *
     * @throws IOException
     *         if the tree cannot be written or read
     */
    @Test
    void shouldRestoreTreeWithLegacyLineCounters(@TempDir final Path tempDir) throws IOException {
        Path saved = tempDir.resolve("tree.xml");
        Node tree = createSerializable();

        var xmlStream = new NodeXmlStream();
        xmlStream.write(saved, tree);
        Files.writeString(saved, convertToLegacyFormat(Files.readString(saved)));

        Assertions.assertThat(Files.readString(saved))
                .contains("<coveredPerLine", "<missedPerLine")
                .doesNotContain("<lineCounters>");

        Assertions.assertThat(xmlStream.read(saved)).usingRecursiveComparison().isEqualTo(tree);
    }

    /**
     * Verifies that the modified lines of old builds can still be read: they have been stored in the field
     * {@code changedLines} (compact format) or in the field {@code modifiedLines} (default collection format).
     *
     * @param legacyModifiedLines
     *         the XML element of the legacy format that is added to the first file
     * @param tempDir
     *         the folder for the stored tree
     *
     * @throws IOException
     *         if the coverage tree cannot be written or read
     */
    @ParameterizedTest
    @ValueSource(
            strings = {
                "<changedLines>[3, 4]</changedLines>",
                "<modifiedLines>[3, 4]</modifiedLines>",
                "<modifiedLines class=\"tree-set\"><no-comparator/><int>3</int><int>4</int></modifiedLines>"
            })
    void shouldRestoreTreeWithLegacyModifiedLines(final String legacyModifiedLines, @TempDir final Path tempDir)
            throws IOException {
        Path saved = tempDir.resolve("tree.xml");

        var xmlStream = new NodeXmlStream();
        var tree = createSerializable();
        xmlStream.write(saved, tree);
        var xml = Files.readString(saved);
        Assertions.assertThat(xml).doesNotContain("changedLines", "modifiedLines");
        Files.writeString(saved, xml.replaceFirst("(<file(?: [^>]*)?>)", "$1" + legacyModifiedLines));

        var changes = ChangeSet.fromLegacyTree(xmlStream.read(saved));

        var firstFile = tree.getAllFileNodes().get(0);
        Assertions.assertThat(changes.hasModifiedLines()).isTrue();
        Assertions.assertThat(changes.hasModifiedLines(firstFile.getRelativePath()))
                .isTrue();
        Assertions.assertThat(changes.getModifiedLines(firstFile.getRelativePath()))
                .containsExactly(3, 4);
    }

    @Test
    void shouldConvertMetricMap2String() {
        NavigableMap<Metric, Value> map = new TreeMap<>();

        MetricFractionMapConverter converter = new MetricFractionMapConverter();

        assertThat(converter.marshal(map)).isEqualTo(EMPTY);

        map.put(BRANCH, new Value(BRANCH, 50, 100));
        assertThat(converter.marshal(map)).isEqualTo("[BRANCH: 50:100]");

        map.put(LINE, new Value(LINE, 3, 4));
        assertThat(converter.marshal(map)).isEqualTo("[LINE: 3:4, BRANCH: 50:100]");
    }

    @Test
    void shouldConvertString2MetricMap() {
        var converter = new MetricFractionMapConverter();

        Assertions.assertThat(converter.unmarshal(EMPTY)).isEmpty();
        Assertions.assertThat(converter.unmarshal("[BRANCH: 50/100]"))
                .containsExactly(entry(BRANCH, new Difference(BRANCH, 50, 1)));
        Assertions.assertThat(converter.unmarshal("[LINE: 3/4, BRANCH: -50/100]"))
                .containsExactly(entry(LINE, new Difference(LINE, 75)), entry(BRANCH, new Difference(BRANCH, -50)));
    }

    @Test
    @Issue("https://github.com/jenkinsci/coverage-plugin/issues/643")
    void shouldConvertDeltaMap2String() {
        NavigableMap<Metric, Value> map = new TreeMap<>();

        var converter = new MetricFractionMapConverter();

        map.put(BRANCH, new Difference(BRANCH, 25, 2));
        assertThat(converter.marshal(map)).isEqualTo("[BRANCH: Δ25:2]");

        map.put(LINE, new Difference(LINE, 10));
        map.put(LOC, new Difference(LOC, -16));
        assertThat(converter.marshal(map)).isEqualTo("[LINE: Δ10, BRANCH: Δ25:2, LOC: Δ-16]");
    }

    @Test
    @Issue("https://github.com/jenkinsci/coverage-plugin/issues/643")
    void shouldConvertString2DeltaMap() {
        var converter = new MetricFractionMapConverter();

        Assertions.assertThat(converter.unmarshal("[BRANCH: Δ25:2]"))
                .containsExactly(entry(BRANCH, new Difference(BRANCH, 25, 2)));
        Assertions.assertThat(converter.unmarshal("[LINE: Δ10, BRANCH: Δ-25:2, LOC: Δ-16]"))
                .containsExactly(
                        entry(LINE, new Difference(LINE, 10)),
                        entry(BRANCH, new Difference(BRANCH, -25, 2)),
                        entry(LOC, new Difference(LOC, -16)));
    }

    @Test
    @Issue("https://github.com/jenkinsci/coverage-plugin/issues/643")
    void shouldRoundTripDeltaMap() {
        NavigableMap<Metric, Value> map = new TreeMap<>();

        map.put(LINE, new Difference(LINE, 100, 39));
        map.put(BRANCH, new Difference(BRANCH, 25, 2));
        map.put(INSTRUCTION, new Difference(INSTRUCTION, 1000, 111));
        map.put(METHOD, new Difference(METHOD, -40, 3));
        map.put(Metric.CLASS, new Difference(Metric.CLASS, 0));
        map.put(LOC, new Difference(LOC, -16));

        var converter = new MetricFractionMapConverter();

        Assertions.assertThat(converter.unmarshal(converter.marshal(map))).containsExactlyInAnyOrderEntriesOf(map);
    }

    @Test
    void shouldConvertIntegerMap2String() {
        NavigableMap<Integer, Integer> map = new TreeMap<>();

        IntegerLineMapConverter converter = new IntegerLineMapConverter();

        assertThat(converter.marshal(map)).isEqualTo(EMPTY);

        map.put(10, 20);
        assertThat(converter.marshal(map)).isEqualTo("[10: 20]");

        map.put(15, 25);
        assertThat(converter.marshal(map)).isEqualTo("[10: 20, 15: 25]");
    }

    @Test
    void shouldConvertString2IntegerMap() {
        IntegerLineMapConverter converter = new IntegerLineMapConverter();

        Assertions.assertThat(converter.unmarshal(EMPTY)).isEmpty();
        Assertions.assertThat(converter.unmarshal("[15: 25]")).containsExactly(entry(15, 25));
        Assertions.assertThat(converter.unmarshal("[15:25, 10: 20]")).containsExactly(entry(10, 20), entry(15, 25));
    }

    @Test
    void shouldConvertIntegerSet2String() {
        NavigableSet<Integer> set = new TreeSet<>();

        IntegerSetConverter converter = new IntegerSetConverter();

        assertThat(converter.marshal(set)).isEqualTo(EMPTY);

        set.add(10);
        assertThat(converter.marshal(set)).isEqualTo("[10]");

        set.add(15);
        assertThat(converter.marshal(set)).isEqualTo("[10, 15]");
    }

    @Test
    void shouldConvertString2IntegerSet() {
        IntegerSetConverter converter = new IntegerSetConverter();

        Assertions.assertThat(converter.unmarshal(EMPTY)).isEmpty();
        Assertions.assertThat(converter.unmarshal("[15]")).containsExactly(15);
        Assertions.assertThat(converter.unmarshal("[15, 20]")).containsExactly(15, 20);
    }

    private String convertToLegacyFormat(final String xml) {
        return xml.replaceAll("(?s)<(mcdcPairCounters|functionCallCounters)>.*?</\\1>", "")
                .replaceAll(
                        "(?s)<lineCounters>\\s*<covered([^>]*)>(.*?)</covered>\\s*<missed([^>]*)>(.*?)</missed>"
                                + "\\s*</lineCounters>",
                        "<coveredPerLine$1>$2</coveredPerLine><missedPerLine$3>$4</missedPerLine>");
    }
}
