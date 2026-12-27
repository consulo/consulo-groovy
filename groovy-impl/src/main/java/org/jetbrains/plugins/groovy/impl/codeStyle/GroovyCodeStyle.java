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
package org.jetbrains.plugins.groovy.impl.codeStyle;

import com.intellij.java.impl.psi.codeStyle.JavaImportLayout;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.localize.ApplicationLocalize;
import consulo.groovy.impl.localize.GroovyCodeStyleLocalize;
import consulo.java.localize.JavaCodeStyleLocalize;
import consulo.language.codeStyle.CodeStyle;
import consulo.language.codeStyle.CodeStyleSettings;
import consulo.language.codeStyle.PackageEntry;
import consulo.language.codeStyle.PackageEntryTable;
import consulo.language.codeStyle.WrapType;
import consulo.language.codeStyle.property.CodeStyleChoices;
import consulo.language.codeStyle.property.CodeStylePageType;
import consulo.language.codeStyle.property.CodeStyleProperty;
import consulo.language.codeStyle.property.CodeStylePropertyGroup;
import consulo.language.codeStyle.property.CodeStyleValues;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import org.jetbrains.plugins.groovy.GroovyLanguage;

import java.util.List;

/**
 * The options of the code style only Groovy has. The names in {@code .editorconfig} are the ones of IntelliJ IDEA.
 *
 * @author VISTALL
 * @since 2026-12-27
 */
public final class GroovyCodeStyle {
    private static final int MAX_COUNT = 999;

    public static final CodeStylePropertyGroup GROUP = CodeStylePropertyGroup.create("GroovyCodeStyleSettings");

    public static final CodeStylePageType IMPORTS = new CodeStylePageType("groovy.imports", JavaCodeStyleLocalize.pageImports());

    /**
     * Defines if 'flying geese' style should be used for curly braces formatting, e.g. if we want to format code like
     * <p/>
     * <pre>
     *     class Test {
     *         {
     *             System.out.println();
     *         }
     *     }
     * </pre>
     * to
     * <pre>
     *     class Test { {
     *         System.out.println();
     *     } }
     * </pre>
     */
    public static final CodeStyleProperty<Boolean> USE_FLYING_GEESE_BRACES = GROUP.bool("USE_FLYING_GEESE_BRACES")
        .title(GroovyCodeStyleLocalize.optionUseFlyingGeeseBraces())
        .section(StandardCodeStyle.BRACE_STYLE.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_IN_NAMED_ARGUMENT = GROUP.bool("SPACE_IN_NAMED_ARGUMENT")
        .title(GroovyCodeStyleLocalize.optionSpaceInNamedArgument())
        .section(StandardCodeStyle.SPACE_AFTER_COMMA.getSection())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_MULTILINE_LIST_OR_MAP = GROUP.bool("ALIGN_MULTILINE_LIST_OR_MAP")
        .title(GroovyCodeStyleLocalize.optionAlignMultilineListOrMap())
        .section(GroovyCodeStyleLocalize.sectionListOrMap())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_LIST_OR_MAP = GROUP.bool("SPACE_WITHIN_LIST_OR_MAP")
        .title(GroovyCodeStyleLocalize.optionSpaceWithinListOrMap())
        .section(StandardCodeStyle.SPACE_WITHIN_PARENTHESES.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> ALIGN_NAMED_ARGS_IN_MAP = GROUP.bool("ALIGN_NAMED_ARGS_IN_MAP")
        .title(GroovyCodeStyleLocalize.optionAlignNamedArgsInMap())
        .section(GroovyCodeStyleLocalize.sectionListOrMap())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_BEFORE_CLOSURE_LBRACE = GROUP.bool("SPACE_BEFORE_CLOSURE_LBRACE")
        .title(GroovyCodeStyleLocalize.optionSpaceBeforeClosureLbrace())
        .section(StandardCodeStyle.SPACE_BEFORE_CLASS_LBRACE.getSection())
        .defaultValue(true)
        .externalName("space_before_closure_left_brace")
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_GSTRING_INJECTION_BRACES =
        GROUP.bool("SPACE_WITHIN_GSTRING_INJECTION_BRACES")
            .title(GroovyCodeStyleLocalize.optionSpaceWithinGstringInjectionBraces())
            .section(StandardCodeStyle.SPACE_WITHIN_PARENTHESES.getSection())
            .build();

    public static final CodeStyleProperty<Boolean> SPACE_WITHIN_TUPLE_EXPRESSION = GROUP.bool("SPACE_WITHIN_TUPLE_EXPRESSION")
        .title(GroovyCodeStyleLocalize.optionSpaceWithinTupleExpression())
        .section(StandardCodeStyle.SPACE_WITHIN_PARENTHESES.getSection())
        .build();

    public static final CodeStyleProperty<Boolean> INDENT_LABEL_BLOCKS = GROUP.bool("INDENT_LABEL_BLOCKS")
        .title(GroovyCodeStyleLocalize.optionIndentLabelBlocks())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> SPACE_AROUND_REGEX_OPERATORS = GROUP.bool("SPACE_AROUND_REGEX_OPERATORS")
        .title(GroovyCodeStyleLocalize.optionSpaceAroundRegexOperators())
        .section(StandardCodeStyle.SPACE_AROUND_ASSIGNMENT_OPERATORS.getSection())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<WrapType> IMPORT_ANNOTATION_WRAP = GROUP.choice("IMPORT_ANNOTATION_WRAP", CodeStyleChoices.WRAP)
        .title(GroovyCodeStyleLocalize.optionImportAnnotationWrap())
        .section(GroovyCodeStyleLocalize.optionImportAnnotationWrap())
        .defaultValue(WrapType.ALWAYS)
        .build();

    public static final CodeStyleProperty<Boolean> USE_FQ_CLASS_NAMES = GROUP.bool("USE_FQ_CLASS_NAMES")
        .title(JavaCodeStyleLocalize.optionUseFqClassNames())
        .build();

    public static final CodeStyleProperty<Boolean> USE_FQ_CLASS_NAMES_IN_JAVADOC = GROUP.bool("USE_FQ_CLASS_NAMES_IN_JAVADOC")
        .title(ApplicationLocalize.checkboxUseFullyQualifiedClassNamesInJavadoc())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> USE_SINGLE_CLASS_IMPORTS = GROUP.bool("USE_SINGLE_CLASS_IMPORTS")
        .title(JavaCodeStyleLocalize.optionUseSingleClassImports())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<Boolean> INSERT_INNER_CLASS_IMPORTS = GROUP.bool("INSERT_INNER_CLASS_IMPORTS")
        .title(JavaCodeStyleLocalize.optionInsertInnerClassImports())
        .build();

    public static final CodeStyleProperty<Integer> CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND =
        GROUP.integer("CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND", 0, MAX_COUNT)
            .title(JavaCodeStyleLocalize.optionClassCountToUseImportOnDemand())
            .defaultValue(5)
            .build();

    public static final CodeStyleProperty<Integer> NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND =
        GROUP.integer("NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND", 0, MAX_COUNT)
            .title(JavaCodeStyleLocalize.optionNamesCountToUseImportOnDemand())
            .defaultValue(3)
            .build();

    public static final CodeStyleProperty<PackageEntryTable> PACKAGES_TO_USE_IMPORT_ON_DEMAND =
        JavaImportLayout.packages(GROUP, "PACKAGES_TO_USE_IMPORT_ON_DEMAND", JavaImportLayout.defaultPackages())
            .title(JavaCodeStyleLocalize.optionPackagesToUseImportOnDemand())
            .build();

    public static final CodeStyleProperty<Boolean> LAYOUT_STATIC_IMPORTS_SEPARATELY = GROUP.bool("LAYOUT_STATIC_IMPORTS_SEPARATELY")
        .title(JavaCodeStyleLocalize.optionLayoutStaticImportsSeparately())
        .defaultValue(true)
        .build();

    public static final CodeStyleProperty<PackageEntryTable> IMPORT_LAYOUT_TABLE =
        JavaImportLayout.packages(GROUP, "IMPORT_LAYOUT_TABLE", defaultLayout())
            .title(JavaCodeStyleLocalize.optionImportLayoutTable())
            .externalName("imports_layout")
            .build();

    private GroovyCodeStyle() {
    }

    /**
     * @return the code style of Groovy for the file of the element
     */
    @RequiredReadAction
    public static CodeStyleValues of(PsiElement element) {
        PsiFile file = element.getContainingFile();
        return of(file == null ? CodeStyle.getSettings(element.getProject()) : CodeStyle.getSettings(file));
    }

    public static CodeStyleValues of(CodeStyleSettings settings) {
        return settings.getValues(GroovyLanguage.INSTANCE);
    }

    private static PackageEntryTable defaultLayout() {
        return JavaImportLayout.of(List.of(
            PackageEntry.ALL_OTHER_IMPORTS_ENTRY,
            PackageEntry.BLANK_LINE_ENTRY,
            new PackageEntry(false, "javax", true),
            new PackageEntry(false, "java", true),
            PackageEntry.BLANK_LINE_ENTRY,
            PackageEntry.ALL_OTHER_STATIC_IMPORTS_ENTRY
        ));
    }
}
