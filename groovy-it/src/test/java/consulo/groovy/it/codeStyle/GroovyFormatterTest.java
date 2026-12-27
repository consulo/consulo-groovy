/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.groovy.it.codeStyle;

import consulo.it.AllowLogError;
import consulo.it.CodeInsightTestFixture;
import consulo.it.HeadlessProjectExtension;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.property.CodeStylePropertyGroup;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.StandardCodeStyle;
import org.jetbrains.plugins.groovy.impl.codeStyle.GroovyCodeStyle;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Formats the files of {@code testdata}: the text, a line of dashes, and what it has to become. The options are lines at the top or
 * in {@link #OPTIONS}.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtendWith(HeadlessProjectExtension.class)
public class GroovyFormatterTest {
    private static final Path TEST_DATA = Path.of("..", "testdata", "groovy");

    private static final Pattern OPTION_LINE = Pattern.compile("(?m)^<option>(\\w+)=(\\w+)</option>\n");

    private static final Map<String, List<String>> OPTIONS = Map.ofEntries(
        Map.entry("alignAssignments", List.of("ALIGN_MULTILINE_ASSIGNMENT=true")),
        Map.entry("alignBinaries", List.of("ALIGN_MULTILINE_BINARY_OPERATION=true")),
        Map.entry("alignChainedCalls", List.of("ALIGN_MULTILINE_CHAINED_METHODS=true")),
        Map.entry("alignTernaries", List.of("ALIGN_MULTILINE_TERNARY_OPERATION=true")),
        Map.entry("anonymousInCall", List.of("ALIGN_MULTILINE_PARAMETERS_IN_CALLS=true")),
        Map.entry("caseInSwitch", List.of("INDENT_CASE_FROM_SWITCH=false")),
        Map.entry("closureParametersAligned", List.of("ALIGN_MULTILINE_PARAMETERS_IN_CALLS=true")),
        Map.entry("elseIfs", List.of("SPECIAL_ELSE_IF_TREATMENT=false")),
        Map.entry(
            "fieldInColumnsAlignment",
            List.of("ALIGN_GROUP_FIELD_DECLARATIONS=true", "FIELD_ANNOTATION_WRAP=off", "VARIABLE_ANNOTATION_WRAP=off")
        ),
        Map.entry("flyingGeese", List.of("USE_FLYING_GEESE_BRACES=true")),
        Map.entry("forceBraces", List.of("IF_BRACE_FORCE=if_multiline", "FOR_BRACE_FORCE=if_multiline", "WHILE_BRACE_FORCE=if_multiline")),
        Map.entry("noFlyingGeese", List.of("SPACE_IN_NAMED_ARGUMENT=false")),
        Map.entry("spaceAfterTypeCast", List.of("SPACE_AFTER_TYPE_CAST=false", "SPACE_WITHIN_CAST_PARENTHESES=true"))
    );

    /**
     * The old names of the options in the lines at the top.
     */
    private static final Map<String, String> BRACE_STYLES = Map.of("next_line_shifted", "3", "next_line_shifted2", "4");

    /**
     * What the formatter does not do as expected: the indent of labels, names of a map in parentheses, a table under a label with a
     * text, comments before a comma.
     */
    private static final Set<String> NOT_SUPPORTED = Set.of(
        "labelIndent.test",
        "labelIndentAbsolute.test",
        "mapInArgumentList.test",
        "spockTableWithStringComment.test",
        "stuffAfterLineComments.test"
    );

    static Stream<String> files() throws IOException {
        return Stream.concat(files("formatter"), files("codeStyle"));
    }

    private static Stream<String> files(String directory) throws IOException {
        try (Stream<Path> files = Files.list(TEST_DATA.resolve(directory))) {
            return files.map(file -> file.getFileName().toString())
                .filter(name -> !NOT_SUPPORTED.contains(name))
                .map(name -> directory + "/" + name)
                .sorted()
                .toList()
                .stream();
        }
    }

    @ParameterizedTest
    @MethodSource("files")
    // the injectors of literals and comments need modules which are not there in a test
    @AllowLogError("consulo.component.internal.NewExtensionPointImpl")
    public void format(String path, CodeInsightTestFixture fixture) throws Exception {
        String data = Files.readString(TEST_DATA.resolve(path)).replace("\r", "");
        CodeStyleSettings settings = new CodeStyleSettings();
        CodeStyleValues values = GroovyCodeStyle.of(settings);
        values.set(StandardCodeStyle.INDENT_SIZE, 2);
        values.set(StandardCodeStyle.CONTINUATION_INDENT_SIZE, 4);
        values.set(StandardCodeStyle.TAB_SIZE, 2);

        Matcher options = OPTION_LINE.matcher(data);
        while (options.find()) {
            String text = options.group(2).toLowerCase();
            set(values, options.group(1), BRACE_STYLES.getOrDefault(text, text));
        }
        String name = path.substring(path.indexOf('/') + 1, path.lastIndexOf('.'));
        for (String option : name.startsWith("geese") ? List.of("USE_FLYING_GEESE_BRACES=true") : OPTIONS.getOrDefault(name, List.of())) {
            String[] parts = option.split("=");
            set(values, parts[0], parts[1]);
        }

        String[] texts = options.replaceAll("").split("(?m)^-{5,}\n");
        assertThat(texts).hasSize(2);
        assertThat(GroovyFormatting.format(fixture, texts[0], settings).stripTrailing()).isEqualTo(texts[1].stripTrailing());
    }

    private static void set(CodeStyleValues values, String name, String text) {
        for (CodeStylePropertyGroup group : List.of(GroovyCodeStyle.GROUP, StandardCodeStyle.GROUP)) {
            CodeStyleProperty<?> property = group.findProperty(name);
            if (property != null) {
                assertThat(property.setFromText(values, text)).as(name + "=" + text).isTrue();
                return;
            }
        }
        throw new AssertionError("No option " + name);
    }
}
