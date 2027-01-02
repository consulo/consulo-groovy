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
import consulo.document.util.TextRange;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElement;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrLiteral;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrStringContent;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrStringInjection;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.literals.GrLiteralImpl;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.literals.GrStringImpl;
import org.jetbrains.plugins.groovy.lang.psi.util.GrStringUtil;

import java.util.List;

/**
 * @author Max Medvedev
 */
public class ConvertMultilineStringToSingleLineIntention extends Intention {
    private static final Logger LOG = Logger.getInstance(ConvertMultilineStringToSingleLineIntention.class);

    public static final LocalizeValue hint = GroovyIntentionLocalize.convertMultilineStringToSingleLineIntentionName();

    @Override
    public String getId() {
        return "groovy.ConvertMultilineStringToSingleLineIntention";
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
        return GroovyIntentionLocalize.intentionConvertMultilineStringToSingleLineDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionConvertMultilineStringToSingleLineBefore(),
            GroovyIntentionLocalize.intentionConvertMultilineStringToSingleLineAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.convertMultilineStringToSingleLineIntentionName();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor)
        throws IncorrectOperationException {
        String quote = element.getText().substring(0, 1);

        StringBuilder buffer = new StringBuilder();
        buffer.append(quote);

        GrExpression old;

        if (element instanceof GrLiteralImpl) {
            appendSimpleStringValue(element, buffer, quote);
            old = (GrExpression) element;
        }
        else {
            GrStringImpl gstring = (GrStringImpl) element;
            for (GroovyPsiElement child : gstring.getAllContentParts()) {
                if (child instanceof GrStringContent) {
                    appendSimpleStringValue(child, buffer, "\"");
                }
                else if (child instanceof GrStringInjection) {
                    buffer.append(child.getText());
                }
            }
            old = gstring;
        }

        buffer.append(quote);
        try {
            int offset = editor.getCaretModel().getOffset();
            TextRange range = old.getTextRange();
            int shift;

            if (range.getStartOffset() == offset) {
                shift = 0;
            }
            else if (range.getStartOffset() == offset - 1) {
                shift = -1;
            }
            else if (range.getEndOffset() == offset) {
                shift = -4;
            }
            else if (range.getEndOffset() == offset + 1) {
                shift = -3;
            }
            else {
                shift = -2;
            }

            GrExpression newLiteral = GroovyPsiElementFactory.getInstance(project).createExpressionFromText
                (buffer.toString());
            old.replaceWithExpression(newLiteral, true);

            if (shift != 0) {
                editor.getCaretModel().moveToOffset(offset + shift);
            }
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
        }
    }

    @RequiredReadAction
    private static void appendSimpleStringValue(PsiElement element, StringBuilder buffer, String quote) {
        String text = GrStringUtil.removeQuotes(element.getText());
        if ("'".equals(quote)) {
            GrStringUtil.escapeAndUnescapeSymbols(text, "\n'", "", buffer);
        }
        else {
            GrStringUtil.escapeAndUnescapeSymbols(text, "\"\n", "", buffer);
        }
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> {
            if (!(element instanceof GrLiteral)) {
                return false;
            }

            String text = element.getText();
            String quote = GrStringUtil.getStartQuote(text);
            return GrStringUtil.TRIPLE_QUOTES.equals(quote) || GrStringUtil.TRIPLE_DOUBLE_QUOTES.equals(quote);
        };
    }
}
