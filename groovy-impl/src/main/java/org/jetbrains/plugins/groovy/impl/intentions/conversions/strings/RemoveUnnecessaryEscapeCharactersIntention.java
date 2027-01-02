/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package org.jetbrains.plugins.groovy.impl.intentions.conversions.strings;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.document.util.TextRange;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.ast.ASTNode;
import consulo.language.ast.IElementType;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;
import org.jetbrains.plugins.groovy.lang.parser.GroovyElementTypes;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrLiteral;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrString;

import java.util.List;

import static org.jetbrains.plugins.groovy.lang.psi.util.GrStringUtil.*;

/**
 * @author Max Medvedev
 */
public class RemoveUnnecessaryEscapeCharactersIntention extends Intention {
    public static final String HINT = "Remove unnecessary escape characters";

    @Override
    public String getId() {
        return "groovy.RemoveUnnecessaryEscapeCharactersIntention";
    }

    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{GroovyIntentionLocalize.intentionGroupConversions()};
    }

    @Override
    public LocalizeValue getDescription() {
        return GroovyIntentionLocalize.intentionRemoveUnnecessaryEscapeCharactersDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionRemoveUnnecessaryEscapeCharactersBefore(),
            GroovyIntentionLocalize.intentionRemoveUnnecessaryEscapeCharactersAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.removeUnnecessaryEscapeCharactersIntentionName();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        Document document = editor.getDocument();
        TextRange range = element.getTextRange();

        document.replaceString(range.getStartOffset(), range.getEndOffset(), removeUnnecessaryEscapeSymbols((GrLiteral) element));
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> {
            if (!(element instanceof GrLiteral)) {
                return false;
            }

            String text = element.getText();
            return getStartQuote(text) != null && !removeUnnecessaryEscapeSymbols((GrLiteral) element).equals(text);
        };
    }

    @RequiredReadAction
    private static String removeUnnecessaryEscapeSymbols(GrLiteral literal) {
        String text = literal.getText();
        String quote = getStartQuote(text);
        String value = removeQuotes(text);

        StringBuilder buffer = new StringBuilder();
        buffer.append(quote);

        if (quote == "'") {
            escapeAndUnescapeSymbols(value, "", "\"$", buffer);
        }
        else if (quote == "'''") {
            int position = buffer.length();
            escapeAndUnescapeSymbols(value, "", "\"'$n", buffer);
            fixAllTripleQuotes(buffer, position);
        }
        else if (quote == "\"") {
            if (literal instanceof GrString) {
                ASTNode node = literal.getNode();
                for (ASTNode child = node.getFirstChildNode(); child != null; child = child.getTreeNext()) {
                    IElementType type = child.getElementType();
                    if (type == GroovyTokenTypes.mGSTRING_BEGIN || type == GroovyTokenTypes.mGSTRING_END) {
                        continue;
                    }
                    if (type == GroovyElementTypes.GSTRING_INJECTION) {
                        buffer.append(child.getText());
                    }
                    else {
                        escapeAndUnescapeSymbols(child.getText(), "", "'", buffer);
                    }
                }
            }
            else {
                escapeAndUnescapeSymbols(value, "", "'", buffer);
            }
        }
        else if (quote == "\"\"\"") {
            if (literal instanceof GrString) {
                ASTNode node = literal.getNode();
                for (ASTNode child = node.getFirstChildNode(); child != null; child = child.getTreeNext()) {
                    IElementType type = child.getElementType();
                    if (type == GroovyTokenTypes.mGSTRING_BEGIN || type == GroovyTokenTypes.mGSTRING_END) {
                        continue;
                    }
                    if (type == GroovyElementTypes.GSTRING_INJECTION) {
                        buffer.append(child.getText());
                    }
                    else {
                        int position = buffer.length();
                        escapeAndUnescapeSymbols(child.getText(), "", "\"'n", buffer);
                        fixAllTripleDoubleQuotes(buffer, position);
                    }
                }
            }
            else {
                int position = buffer.length();
                escapeAndUnescapeSymbols(value, "", "\"'n", buffer);
                fixAllTripleDoubleQuotes(buffer, position);
            }
        }
        else {
            return text;
        }

        buffer.append(quote);

        return buffer.toString();
    }
}
