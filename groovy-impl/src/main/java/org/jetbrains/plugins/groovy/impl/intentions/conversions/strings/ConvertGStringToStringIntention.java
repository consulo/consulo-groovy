/*
 * Copyright 2000-2014 JetBrains s.r.o.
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

import com.intellij.java.language.psi.CommonClassNames;
import com.intellij.java.language.psi.PsiType;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrClosableBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.branch.GrReturnStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrBinaryExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrLiteral;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrStringInjection;
import org.jetbrains.plugins.groovy.lang.psi.impl.PsiImplUtil;
import org.jetbrains.plugins.groovy.lang.psi.util.GrStringUtil;
import org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil;

import java.util.ArrayList;
import java.util.List;

public class ConvertGStringToStringIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.ConvertGStringToStringIntention";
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
        return GroovyIntentionLocalize.intentionConvertGStringToStringDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionConvertGStringToStringBefore(),
            GroovyIntentionLocalize.intentionConvertGStringToStringAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.convertGStringToStringIntentionName();
    }

    @Override
    @Nonnull
    public PsiElementPredicate getElementPredicate() {
        return new ConvertibleGStringLiteralPredicate();
    }

    @Override
    @RequiredWriteAction
    public void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        GrLiteral exp = (GrLiteral) element;
        PsiImplUtil.replaceExpression(convertGStringLiteralToStringLiteral(exp), exp);
    }

    @RequiredReadAction
    public static String convertGStringLiteralToStringLiteral(GrLiteral literal) {
        PsiElement child = literal.getFirstChild();
        if (child == null) {
            return literal.getText();
        }
        String text;

        List<String> list = new ArrayList<>();

        PsiElement prevSibling = null;
        PsiElement nextSibling;
        do {
            text = child.getText();
            nextSibling = child.getNextSibling();
            if (child instanceof GrStringInjection stringInjection) {
                if (stringInjection.getClosableBlock() != null) {
                    text = prepareClosableBlock(stringInjection.getClosableBlock());
                }
                else if (stringInjection.getExpression() != null) {
                    text = prepareExpression(stringInjection.getExpression());
                }
                else {
                    text = child.getText();
                }
            }
            else {
                text = prepareText(text, prevSibling == null, nextSibling == null,
                    nextSibling instanceof GrClosableBlock || nextSibling instanceof GrReferenceExpression
                );
            }
            if (text != null) {
                list.add(text);
            }
            prevSibling = child;
            child = child.getNextSibling();
        }
        while (child != null);

        StringBuilder builder = new StringBuilder(literal.getTextLength() * 2);

        if (list.isEmpty()) {
            return "''";
        }

        builder.append(list.get(0));
        for (int i = 1; i < list.size(); i++) {
            builder.append(" + ").append(list.get(i));
        }
        return builder.toString();
    }

    @RequiredReadAction
    private static String prepareClosableBlock(GrClosableBlock block) {
        GrStatement statement = block.getStatements()[0];
        GrExpression expr;
        if (statement instanceof GrReturnStatement) {
            expr = ((GrReturnStatement) statement).getReturnValue();
        }
        else {
            expr = (GrExpression) statement;
        }
        return prepareExpression(expr);
    }

    @RequiredReadAction
    private static String prepareExpression(GrExpression expr) {
        if (PsiUtil.isThisOrSuperRef(expr)) {
            return expr.getText();
        }
        String text = expr.getText();

        PsiType type = expr.getType();
        if (type != null && CommonClassNames.JAVA_LANG_STRING.equals(type.getCanonicalText())) {
            if (expr instanceof GrBinaryExpression && GroovyTokenTypes.mPLUS.equals(((GrBinaryExpression) expr)
                .getOperationTokenType())) {
                return '(' + text + ')';
            }
            else {
                return text;
            }
        }
        else {
            return "String.valueOf(" + text + ")";
        }
    }

    @Nullable
    private static String prepareText(String text, boolean isFirst, boolean isLast, boolean isBeforeInjection) {
        if (isFirst) {
            if (text.startsWith("\"\"\"")) {
                text = text.substring(3);
            }
            else if (text.startsWith("\"")) {
                text = text.substring(1);
            }
        }
        if (isLast) {
            if (text.endsWith("\"\"\"")) {
                text = text.substring(0, text.length() - 3);
            }
            else if (text.endsWith("\"")) {
                text = text.substring(0, text.length() - 1);
            }
        }
        if (isBeforeInjection) {
            text = text.substring(0, text.length() - 1);
        }
        if (text.isEmpty()) {
            return null;
        }


        StringBuilder buffer = new StringBuilder();
        if (text.indexOf('\n') >= 0) {
            GrStringUtil.escapeAndUnescapeSymbols(text, "", "\"$", buffer);
            GrStringUtil.fixAllTripleQuotes(buffer, 0);
        }
        else {
            GrStringUtil.escapeAndUnescapeSymbols(text, "'", "\"$", buffer);
        }
        return GrStringUtil.addQuotes(buffer.toString(), false);
    }
}
