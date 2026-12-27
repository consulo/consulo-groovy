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

import com.intellij.java.impl.psi.codeStyle.PackageListField;
import consulo.annotation.component.ExtensionImpl;
import consulo.groovy.impl.localize.GroovyCodeStyleLocalize;
import consulo.language.Language;
import consulo.language.codeStyle.property.CodeStyleDescription;
import consulo.language.codeStyle.property.LanguageCodeStyleProvider;
import consulo.language.codeStyle.property.StandardCodeStyle;
import consulo.language.codeStyle.property.StandardCodeStylePages;
import consulo.language.codeStyle.property.StandardIndents;
import consulo.localize.LocalizeValue;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;

/**
 * @author VISTALL
 * @since 2026-12-27
 */
@ExtensionImpl
public class GroovyCodeStyleProvider implements LanguageCodeStyleProvider {
    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public void describe(CodeStyleDescription description) {
        description.group(GroovyCodeStyle.GROUP);
        description.defaults()
            .set(StandardCodeStyle.SPACE_WITHIN_BRACES, true)
            .set(StandardCodeStyle.KEEP_SIMPLE_CLASSES_IN_ONE_LINE, true)
            .set(StandardCodeStyle.KEEP_SIMPLE_METHODS_IN_ONE_LINE, true);

        description.indents(StandardIndents.SMART)
            .add(StandardCodeStyle.LABEL_INDENT_SIZE)
            .add(StandardCodeStyle.LABEL_INDENT_ABSOLUTE)
            .add(GroovyCodeStyle.INDENT_LABEL_BLOCKS);
        description.page(StandardCodeStylePages.INDENTS).sample(GroovyCodeStyleLocalize.codestyleIndents(), GroovyFileType.INSTANCE);

        describeSpaces(description);
        describeBlankLines(description);
        describeWrapping(description);
        describeImports(description);

        description.page(StandardCodeStylePages.CODE_GENERATION)
            .add(
                StandardCodeStyle.LINE_COMMENT_AT_FIRST_COLUMN,
                StandardCodeStyle.LINE_COMMENT_ADD_SPACE,
                StandardCodeStyle.BLOCK_COMMENT_AT_FIRST_COLUMN
            );
    }

    private static void describeSpaces(CodeStyleDescription description) {
        description.page(StandardCodeStylePages.SPACES)
            .sample(GroovyCodeStyleLocalize.codestyleSpaces(), GroovyFileType.INSTANCE)
            .add(
                StandardCodeStyle.SPACE_BEFORE_METHOD_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_METHOD_CALL_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_IF_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_FOR_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_WHILE_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_SWITCH_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_CATCH_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_SYNCHRONIZED_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_ANOTATION_PARAMETER_LIST,
                StandardCodeStyle.SPACE_AROUND_ASSIGNMENT_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_LOGICAL_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_EQUALITY_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_RELATIONAL_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_BITWISE_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_ADDITIVE_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_MULTIPLICATIVE_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_SHIFT_OPERATORS,
                StandardCodeStyle.SPACE_AROUND_UNARY_OPERATOR,
                StandardCodeStyle.SPACE_BEFORE_CLASS_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_METHOD_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_IF_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_ELSE_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_FOR_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_WHILE_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_SWITCH_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_TRY_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_CATCH_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_FINALLY_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_SYNCHRONIZED_LBRACE,
                StandardCodeStyle.SPACE_BEFORE_ELSE_KEYWORD,
                StandardCodeStyle.SPACE_BEFORE_CATCH_KEYWORD,
                StandardCodeStyle.SPACE_BEFORE_FINALLY_KEYWORD,
                StandardCodeStyle.SPACE_WITHIN_BRACES,
                StandardCodeStyle.SPACE_WITHIN_BRACKETS,
                StandardCodeStyle.SPACE_WITHIN_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_METHOD_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_METHOD_CALL_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_EMPTY_METHOD_CALL_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_IF_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_FOR_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_WHILE_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_SWITCH_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_CATCH_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_SYNCHRONIZED_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_CAST_PARENTHESES,
                StandardCodeStyle.SPACE_WITHIN_ANNOTATION_PARENTHESES,
                StandardCodeStyle.SPACE_BEFORE_QUEST,
                StandardCodeStyle.SPACE_AFTER_QUEST,
                StandardCodeStyle.SPACE_BEFORE_COLON,
                StandardCodeStyle.SPACE_AFTER_COLON,
                StandardCodeStyle.SPACE_AFTER_COMMA_IN_TYPE_ARGUMENTS,
                StandardCodeStyle.SPACE_BEFORE_TYPE_PARAMETER_LIST,
                StandardCodeStyle.SPACE_BEFORE_COMMA,
                StandardCodeStyle.SPACE_AFTER_COMMA,
                StandardCodeStyle.SPACE_BEFORE_SEMICOLON,
                StandardCodeStyle.SPACE_AFTER_SEMICOLON,
                StandardCodeStyle.SPACE_AFTER_TYPE_CAST,
                GroovyCodeStyle.SPACE_AROUND_REGEX_OPERATORS,
                GroovyCodeStyle.SPACE_BEFORE_CLOSURE_LBRACE,
                GroovyCodeStyle.SPACE_WITHIN_LIST_OR_MAP,
                GroovyCodeStyle.SPACE_WITHIN_GSTRING_INJECTION_BRACES,
                GroovyCodeStyle.SPACE_WITHIN_TUPLE_EXPRESSION,
                GroovyCodeStyle.SPACE_IN_NAMED_ARGUMENT
            );
    }

    private static void describeBlankLines(CodeStyleDescription description) {
        description.page(StandardCodeStylePages.BLANK_LINES)
            .sample(GroovyCodeStyleLocalize.codestyleBlanklines(), GroovyFileType.INSTANCE)
            .add(
                StandardCodeStyle.KEEP_BLANK_LINES_IN_DECLARATIONS,
                StandardCodeStyle.KEEP_BLANK_LINES_IN_CODE,
                StandardCodeStyle.KEEP_BLANK_LINES_BEFORE_RBRACE,
                StandardCodeStyle.BLANK_LINES_BEFORE_PACKAGE,
                StandardCodeStyle.BLANK_LINES_AFTER_PACKAGE,
                StandardCodeStyle.BLANK_LINES_BEFORE_IMPORTS,
                StandardCodeStyle.BLANK_LINES_AFTER_IMPORTS,
                StandardCodeStyle.BLANK_LINES_AROUND_CLASS,
                StandardCodeStyle.BLANK_LINES_AFTER_CLASS_HEADER,
                StandardCodeStyle.BLANK_LINES_AROUND_FIELD_IN_INTERFACE,
                StandardCodeStyle.BLANK_LINES_AROUND_FIELD,
                StandardCodeStyle.BLANK_LINES_AROUND_METHOD_IN_INTERFACE,
                StandardCodeStyle.BLANK_LINES_AROUND_METHOD,
                StandardCodeStyle.BLANK_LINES_BEFORE_METHOD_BODY
            );
    }

    private static void describeWrapping(CodeStyleDescription description) {
        description.page(StandardCodeStylePages.WRAPPING)
            .sample(GroovyCodeStyleLocalize.codestyleWrapping(), GroovyFileType.INSTANCE)
            .sampleRightMargin(37)
            .add(
                StandardCodeStyle.RIGHT_MARGIN,
                StandardCodeStyle.VISUAL_GUIDES,
                StandardCodeStyle.WRAP_ON_TYPING,
                StandardCodeStyle.KEEP_CONTROL_STATEMENT_IN_ONE_LINE,
                StandardCodeStyle.KEEP_LINE_BREAKS,
                StandardCodeStyle.KEEP_FIRST_COLUMN_COMMENT,
                StandardCodeStyle.CALL_PARAMETERS_WRAP,
                StandardCodeStyle.PREFER_PARAMETERS_WRAP,
                StandardCodeStyle.CALL_PARAMETERS_LPAREN_ON_NEXT_LINE,
                StandardCodeStyle.CALL_PARAMETERS_RPAREN_ON_NEXT_LINE,
                StandardCodeStyle.METHOD_PARAMETERS_WRAP,
                StandardCodeStyle.METHOD_PARAMETERS_LPAREN_ON_NEXT_LINE,
                StandardCodeStyle.METHOD_PARAMETERS_RPAREN_ON_NEXT_LINE,
                StandardCodeStyle.EXTENDS_LIST_WRAP,
                StandardCodeStyle.THROWS_LIST_WRAP,
                StandardCodeStyle.EXTENDS_KEYWORD_WRAP,
                StandardCodeStyle.THROWS_KEYWORD_WRAP,
                StandardCodeStyle.METHOD_CALL_CHAIN_WRAP,
                StandardCodeStyle.PARENTHESES_EXPRESSION_LPAREN_WRAP,
                StandardCodeStyle.PARENTHESES_EXPRESSION_RPAREN_WRAP,
                StandardCodeStyle.BINARY_OPERATION_WRAP,
                StandardCodeStyle.TERNARY_OPERATION_WRAP,
                StandardCodeStyle.MODIFIER_LIST_WRAP,
                StandardCodeStyle.KEEP_SIMPLE_BLOCKS_IN_ONE_LINE,
                StandardCodeStyle.KEEP_SIMPLE_METHODS_IN_ONE_LINE,
                StandardCodeStyle.KEEP_SIMPLE_CLASSES_IN_ONE_LINE,
                StandardCodeStyle.KEEP_MULTIPLE_EXPRESSIONS_IN_ONE_LINE,
                StandardCodeStyle.FOR_STATEMENT_WRAP,
                StandardCodeStyle.FOR_STATEMENT_LPAREN_ON_NEXT_LINE,
                StandardCodeStyle.FOR_STATEMENT_RPAREN_ON_NEXT_LINE,
                StandardCodeStyle.ASSIGNMENT_WRAP,
                StandardCodeStyle.ASSERT_STATEMENT_WRAP,
                StandardCodeStyle.IF_BRACE_FORCE,
                StandardCodeStyle.WHILE_BRACE_FORCE,
                StandardCodeStyle.FOR_BRACE_FORCE,
                StandardCodeStyle.WRAP_LONG_LINES,
                StandardCodeStyle.METHOD_ANNOTATION_WRAP,
                StandardCodeStyle.CLASS_ANNOTATION_WRAP,
                StandardCodeStyle.FIELD_ANNOTATION_WRAP,
                StandardCodeStyle.PARAMETER_ANNOTATION_WRAP,
                StandardCodeStyle.VARIABLE_ANNOTATION_WRAP,
                StandardCodeStyle.ALIGN_MULTILINE_CHAINED_METHODS,
                StandardCodeStyle.ALIGN_MULTILINE_PARAMETERS,
                StandardCodeStyle.ALIGN_MULTILINE_PARAMETERS_IN_CALLS,
                StandardCodeStyle.ALIGN_MULTILINE_FOR,
                StandardCodeStyle.ALIGN_MULTILINE_BINARY_OPERATION,
                StandardCodeStyle.ALIGN_MULTILINE_ASSIGNMENT,
                StandardCodeStyle.ALIGN_MULTILINE_TERNARY_OPERATION,
                StandardCodeStyle.ALIGN_MULTILINE_THROWS_LIST,
                StandardCodeStyle.ALIGN_THROWS_KEYWORD,
                StandardCodeStyle.ALIGN_MULTILINE_EXTENDS_LIST,
                StandardCodeStyle.ALIGN_MULTILINE_METHOD_BRACKETS,
                StandardCodeStyle.ALIGN_GROUP_FIELD_DECLARATIONS,
                StandardCodeStyle.BRACE_STYLE,
                StandardCodeStyle.CLASS_BRACE_STYLE,
                StandardCodeStyle.METHOD_BRACE_STYLE,
                StandardCodeStyle.ELSE_ON_NEW_LINE,
                StandardCodeStyle.CATCH_ON_NEW_LINE,
                StandardCodeStyle.FINALLY_ON_NEW_LINE,
                StandardCodeStyle.INDENT_CASE_FROM_SWITCH,
                StandardCodeStyle.SPECIAL_ELSE_IF_TREATMENT,
                StandardCodeStyle.ENUM_CONSTANTS_WRAP,
                GroovyCodeStyle.IMPORT_ANNOTATION_WRAP,
                GroovyCodeStyle.USE_FLYING_GEESE_BRACES,
                GroovyCodeStyle.ALIGN_MULTILINE_LIST_OR_MAP,
                GroovyCodeStyle.ALIGN_NAMED_ARGS_IN_MAP
            );
    }

    private static void describeImports(CodeStyleDescription description) {
        description.page(GroovyCodeStyle.IMPORTS)
            .section(LocalizeValue.empty())
            .add(GroovyCodeStyle.USE_SINGLE_CLASS_IMPORTS)
            .add(GroovyCodeStyle.USE_FQ_CLASS_NAMES)
            .add(GroovyCodeStyle.INSERT_INNER_CLASS_IMPORTS)
            .add(GroovyCodeStyle.USE_FQ_CLASS_NAMES_IN_JAVADOC)
            .add(GroovyCodeStyle.CLASS_COUNT_TO_USE_IMPORT_ON_DEMAND)
            .add(GroovyCodeStyle.NAMES_COUNT_TO_USE_IMPORT_ON_DEMAND)
            .add(
                GroovyCodeStyle.PACKAGES_TO_USE_IMPORT_ON_DEMAND,
                onChange -> new PackageListField(GroovyCodeStyle.PACKAGES_TO_USE_IMPORT_ON_DEMAND.getTitle(), false, onChange)
            )
            .add(
                GroovyCodeStyle.IMPORT_LAYOUT_TABLE,
                onChange -> new PackageListField(GroovyCodeStyle.IMPORT_LAYOUT_TABLE.getTitle(), true, onChange)
            )
            .add(GroovyCodeStyle.LAYOUT_STATIC_IMPORTS_SEPARATELY);
    }
}
