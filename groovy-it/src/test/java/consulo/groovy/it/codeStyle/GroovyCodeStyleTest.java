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
import consulo.language.codeStyle.PackageEntry;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.internal.CodeStyleInternalKeys;
import consulo.language.codeStyle.internal.state.CodeStyleSchemeState;
import consulo.language.codeStyle.internal.state.CodeStyleXml;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.util.jdom.JDOMUtil;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.codeStyle.GroovyCodeStyle;
import org.jetbrains.plugins.groovy.impl.editor.GroovyImportOptimizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.StringReader;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The code style of Groovy, from the saved state to the formatted text.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtendWith(HeadlessProjectExtension.class)
public class GroovyCodeStyleTest {
    /**
     * As the versions before the properties have written it.
     */
    private static final String OLD_XML = """
        <value version="173">
          <GroovyCodeStyleSettings>
            <option name="USE_FLYING_GEESE_BRACES" value="true" />
            <option name="IMPORT_ANNOTATION_WRAP" value="1" />
            <option name="CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND" value="99" />
            <option name="PACKAGES_TO_USE_IMPORT_ON_DEMAND">
              <value />
            </option>
            <option name="IMPORT_LAYOUT_TABLE">
              <value>
                <package name="com.example" withSubpackages="true" static="false" />
                <emptyLine />
                <package name="" withSubpackages="true" static="false" />
                <package name="" withSubpackages="true" static="true" />
              </value>
            </option>
          </GroovyCodeStyleSettings>
          <codeStyleSettings language="Groovy">
            <option name="KEEP_LINE_BREAKS" value="false" />
            <option name="SPACE_WITHIN_BRACES" value="false" />
            <indentOptions>
              <option name="INDENT_SIZE" value="2" />
            </indentOptions>
          </codeStyleSettings>
        </value>
        """;

    private static CodeStyleSettings load(String xml) throws Exception {
        CodeStyleSettings settings = new CodeStyleSettings();
        settings.loadState(CodeStyleXml.readScheme(JDOMUtil.load(new StringReader(xml))));
        return settings;
    }

    @Test
    public void oldSettingsAreRead() throws Exception {
        CodeStyleSettings settings = load(OLD_XML);
        CodeStyleValues values = GroovyCodeStyle.of(settings);
        assertThat(values.get(GroovyCodeStyle.USE_FLYING_GEESE_BRACES)).isTrue();
        assertThat(values.get(GroovyCodeStyle.IMPORT_ANNOTATION_WRAP)).isEqualTo(WrapType.NORMAL);
        assertThat(values.get(GroovyCodeStyle.CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND)).isEqualTo(99);
        assertThat(values.get(GroovyCodeStyle.PACKAGES_TO_USE_IMPORT_ON_DEMAND).getEntries()).as("made empty").isEmpty();
        assertThat(values.get(GroovyCodeStyle.IMPORT_LAYOUT_TABLE).getEntries()).containsExactly(
            new PackageEntry(false, "com.example", true),
            PackageEntry.BLANK_LINE_ENTRY,
            PackageEntry.ALL_OTHER_IMPORTS_ENTRY,
            PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY
        );
        assertThat(values.get(StandardCodeStyle.KEEP_LINE_BREAKS)).isFalse();
        assertThat(values.get(StandardCodeStyle.SPACE_WITHIN_BRACES)).isFalse();
        assertThat(values.get(StandardCodeStyle.KEEP_SIMPLE_METHODS_IN_ONE_LINE)).as("a default of groovy").isTrue();
        assertThat(values.get(StandardCodeStyle.INDENT_SIZE)).isEqualTo(2);

        CodeStyleSchemeState state = settings.getState();
        assertThat(state.xml).as("nothing is left as xml").isNull();
        CodeStyleSettings again = new CodeStyleSettings();
        again.loadState(state);
        assertThat(again.getState()).isEqualTo(state);
        assertThat(again).isEqualTo(settings);
    }

    @Test
    public void nothingIsWrittenForDefaults() {
        CodeStyleSchemeState state = new CodeStyleSettings().getState();
        assertThat(state.getGroup("GroovyCodeStyleSettings")).isNull();
        assertThat(state.getLanguage("Groovy")).isNull();
    }

    /**
     * A project shared with IntelliJ IDEA has these in its {@code .editorconfig}.
     */
    @Test
    public void namesOfIntellijIdea() {
        CodeStyleDescription description = CodeStyleDescription.forLanguage(GroovyLanguage.INSTANCE);
        assertThat(description.getExternalId()).isEqualTo("groovy");
        assertExternalName(description, "imports_layout", GroovyCodeStyle.IMPORT_LAYOUT_TABLE);
        assertExternalName(description, "space_before_closure_left_brace", GroovyCodeStyle.SPACE_BEFORE_CLOSURE_LBRACE);
        assertExternalName(description, "use_flying_geese_braces", GroovyCodeStyle.USE_FLYING_GEESE_BRACES);
        assertExternalName(description, "import_annotation_wrap", GroovyCodeStyle.IMPORT_ANNOTATION_WRAP);
        assertExternalName(description, "indent_label_blocks", GroovyCodeStyle.INDENT_LABEL_BLOCKS);
        assertExternalName(description, "block_brace_style", StandardCodeStyle.BRACE_STYLE);
        assertExternalName(description, "spaces_within_list_or_map", GroovyCodeStyle.SPACE_WITHIN_LIST_OR_MAP);
    }

    private static void assertExternalName(CodeStyleDescription description, String name, CodeStyleProperty<?> property) {
        assertThat(description.findByExternalName(name)).as(name).isSameAs(property);
    }

    @Test
    @AllowLogError("consulo.component.internal.NewExtensionPointImpl")
    public void ownOptionsReachTheFormatter(CodeInsightTestFixture fixture) throws Exception {
        String text = "def dunes = [width: 1, height: 2]\ndunes.each { it }\ndef (a, b) = [1, 2]\ndef found = a ==~ b\n";
        CodeStyleSettings settings = new CodeStyleSettings();
        assertThat(GroovyFormatting.format(fixture, text, settings)).isEqualTo(text);

        CodeStyleValues values = GroovyCodeStyle.of(settings);
        values.set(GroovyCodeStyle.SPACE_IN_NAMED_ARGUMENT, false);
        values.set(GroovyCodeStyle.SPACE_WITHIN_LIST_OR_MAP, true);
        values.set(GroovyCodeStyle.SPACE_BEFORE_CLOSURE_LBRACE, false);
        values.set(GroovyCodeStyle.SPACE_WITHIN_TUPLE_EXPRESSION, true);
        values.set(GroovyCodeStyle.SPACE_AROUND_REGEX_OPERATORS, false);
        assertThat(GroovyFormatting.format(fixture, text, settings))
            .isEqualTo("def dunes = [ width:1, height:2 ]\ndunes.each{ it }\ndef ( a, b ) = [ 1, 2 ]\ndef found = a==~b\n");
    }

    @Test
    @AllowLogError("consulo.component.internal.NewExtensionPointImpl")
    public void importsFollowTheLayout(CodeInsightTestFixture fixture) throws Exception {
        String text = """
            import static java.lang.Math.max
            import javax.naming.Context
            import com.example.Tool

            Tool tool
            Context context
            int i = max(1, 2)
            """;
        CodeStyleSettings settings = new CodeStyleSettings();
        assertThat(GroovyFormatting.change(fixture, text, settings, file -> new GroovyImportOptimizer().processFile(file).run())).startsWith("""
            import com.example.Tool

            import javax.naming.Context

            import static java.lang.Math.max
            """);

        CodeStyleValues values = GroovyCodeStyle.of(settings);
        values.set(GroovyCodeStyle.IMPORT_LAYOUT_TABLE, GroovyCodeStyle.IMPORT_LAYOUT_TABLE.fromText("$*,|,javax.**,*"));
        assertThat(GroovyFormatting.change(fixture, text, settings, file -> new GroovyImportOptimizer().processFile(file).run())).startsWith("""
            import static java.lang.Math.max

            import javax.naming.Context
            import com.example.Tool
            """);
    }

    /**
     * As a file with an {@code .editorconfig} has them.
     */
    @Test
    @AllowLogError("consulo.component.internal.NewExtensionPointImpl")
    public void importsFollowTheLayoutOfTheFile(CodeInsightTestFixture fixture) throws Exception {
        String text = "import com.example.Tool\n\nimport static java.lang.Math.max\n\nTool tool\nint i = max(1, 2)\n";
        CodeStyleSettings settings = new CodeStyleSettings();
        CodeStyleValues values = GroovyCodeStyle.of(settings);
        values.set(GroovyCodeStyle.IMPORT_LAYOUT_TABLE, GroovyCodeStyle.IMPORT_LAYOUT_TABLE.fromText("$*,|,*"));
        assertThat(GroovyFormatting.change(fixture, text, null, file -> {
            file.putUserData(CodeStyleInternalKeys.OWN_SETTINGS, settings);
            new GroovyImportOptimizer().processFile(file).run();
        })).startsWith("import static java.lang.Math.max\n\nimport com.example.Tool\n");
    }
}
