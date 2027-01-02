/*
 * Copyright 2000-2012 JetBrains s.r.o.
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

import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrIfStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.branch.GrReturnStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrConditionalExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;

import java.util.List;

/**
 * @author Andreas Arledal
 */
public class ReplaceTernaryWithIfElseIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.ReplaceTernaryWithIfElseIntention";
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
        return GroovyIntentionLocalize.intentionReplaceTernaryWithIfElseDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionReplaceTernaryWithIfElseBefore(),
            GroovyIntentionLocalize.intentionReplaceTernaryWithIfElseAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.replaceTernaryWithIfElseIntentionName();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        GrConditionalExpression parentTernary = findTernary(element);
        GroovyPsiElementFactory groovyPsiElementFactory = GroovyPsiElementFactory.getInstance(project);

        GrReturnStatement parentReturn = (GrReturnStatement) parentTernary.getParent();

        String condition = parentTernary.getCondition().getText();
        GrExpression thenBranch = parentTernary.getThenBranch();
        String thenText = thenBranch != null ? thenBranch.getText() : "";

        GrExpression elseBranch = parentTernary.getElseBranch();
        String elseText = elseBranch != null ? elseBranch.getText() : "";

        String text = "if (" + condition + ") { \nreturn " + thenText + "\n} else {\n return " + elseText + "\n}";
        GrIfStatement ifStatement = (GrIfStatement) groovyPsiElementFactory.createStatementFromText(text);
        ifStatement = parentReturn.replaceWithStatement(ifStatement);
        editor.getCaretModel().moveToOffset(ifStatement.getRParenth().getTextRange().getEndOffset());
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> {
            GrConditionalExpression ternary = findTernary(element);
            if (ternary == null || element == null || ternary.getThenBranch() == null || ternary.getElseBranch() == null) {
                return false;
            }
            if (!(ternary.getParent() instanceof GrReturnStatement)) {
                return false;
            }
            return true;
        };
    }

    @Nullable
    private static GrConditionalExpression findTernary(PsiElement element) {
        GrConditionalExpression ternary = PsiTreeUtil.getParentOfType(element, GrConditionalExpression.class);
        if (ternary == null) {
            GrReturnStatement ret = PsiTreeUtil.getParentOfType(element, GrReturnStatement.class);
            if (ret != null && ret.getReturnValue() instanceof GrConditionalExpression conditionalExpr) {
                ternary = conditionalExpr;
            }
        }
        return ternary;
    }
}
