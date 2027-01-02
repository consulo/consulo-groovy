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
package org.jetbrains.plugins.groovy.impl.intentions.control;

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
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.intentions.utils.ParenthesesUtils;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrConditionalExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.util.GroovyConstantExpressionEvaluator;

import java.util.List;

/**
 * @author Niels Harremoes
 * @author Oscar Toernroth
 */
public class SimplifyTernaryOperatorIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.SimplifyTernaryOperatorIntention";
    }

    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{GroovyIntentionLocalize.intentionGroupControlFlow()};
    }

    @Override
    public LocalizeValue getDescription() {
        return GroovyIntentionLocalize.intentionSimplifyTernaryOperatorDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionSimplifyTernaryOperatorBefore(),
            GroovyIntentionLocalize.intentionSimplifyTernaryOperatorAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.simplifyTernaryOperatorIntentionName();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        if (!(element instanceof GrConditionalExpression)) {
            throw new IncorrectOperationException("Not invoked on a conditional");
        }
        GrConditionalExpression condExp = (GrConditionalExpression) element;
        GrExpression thenBranch = condExp.getThenBranch();
        GrExpression elseBranch = condExp.getElseBranch();

        Object thenVal = GroovyConstantExpressionEvaluator.evaluate(thenBranch);
        if (Boolean.TRUE.equals(thenVal) && elseBranch != null) {
            // aaa ? true : bbb -> aaa || bbb
            GrExpression conditionExp = condExp.getCondition();

            String conditionExpText = getStringToPutIntoOrExpression(conditionExp);
            String elseExpText = getStringToPutIntoOrExpression(elseBranch);
            String newExp = conditionExpText + "||" + elseExpText;
            manageReplace(editor, condExp, conditionExpText, newExp);
            return;
        }

        Object elseVal = GroovyConstantExpressionEvaluator.evaluate(elseBranch);
        if (Boolean.FALSE.equals(elseVal) && thenBranch != null) {
            // aaa ? bbb : false -> aaa && bbb
            GrExpression conditionExp = condExp.getCondition();

            String conditionExpText = getStringToPutIntoAndExpression(conditionExp);
            String thenExpText = getStringToPutIntoAndExpression(thenBranch);


            String newExp = conditionExpText + "&&" + thenExpText;
            manageReplace(editor, condExp, conditionExpText, newExp);
        }
    }

    @RequiredWriteAction
    private static void manageReplace(Editor editor, GrConditionalExpression condExp, String conditionExpText, String newExp) {
        int caretOffset = conditionExpText.length() + 2; // after operation sign

        GrExpression expressionFromText =
            GroovyPsiElementFactory.getInstance(editor.getProject()).createExpressionFromText(newExp, condExp.getContext());

        expressionFromText = (GrExpression) condExp.replace(expressionFromText);

        editor.getCaretModel().moveToOffset(expressionFromText.getTextOffset() + caretOffset); // just past operation sign
    }

    /**
     * Convert an expression into something which can be put inside ( a && b )
     * Wrap in parenthesis, if necessary
     *
     * @param expression
     * @return a string representing the expression
     */
    @Nonnull
    @RequiredReadAction
    private static String getStringToPutIntoAndExpression(GrExpression expression) {
        String expressionText = expression.getText();
        if (ParenthesesUtils.AND_PRECEDENCE < ParenthesesUtils.getPrecedence(expression)) {
            expressionText = "(" + expressionText + ")";
        }
        return expressionText;
    }

    @Nonnull
    @RequiredReadAction
    private static String getStringToPutIntoOrExpression(GrExpression expression) {
        String expressionText = expression.getText();
        if (ParenthesesUtils.OR_PRECEDENCE < ParenthesesUtils.getPrecedence(expression)) {
            expressionText = "(" + expressionText + ")";
        }
        return expressionText;
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> {
            if (!(element instanceof GrConditionalExpression)) {
                return false;
            }

            GrConditionalExpression condExp = (GrConditionalExpression) element;
            PsiType condType = condExp.getType();
            if (condType == null || !PsiType.BOOLEAN.isConvertibleFrom(condType)) {
                return false;
            }

            GrExpression thenBranch = condExp.getThenBranch();
            GrExpression elseBranch = condExp.getElseBranch();

            Object thenVal = GroovyConstantExpressionEvaluator.evaluate(thenBranch);
            if (Boolean.TRUE.equals(thenVal) && elseBranch != null) {
                return true;
            }

            Object elseVal = GroovyConstantExpressionEvaluator.evaluate(elseBranch);
            if (thenBranch != null && Boolean.FALSE.equals(elseVal)) {
                return true;
            }

            return false;
        };
    }
}
