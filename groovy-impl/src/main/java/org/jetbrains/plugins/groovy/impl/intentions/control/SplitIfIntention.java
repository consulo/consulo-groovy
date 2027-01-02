/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrIfStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrBinaryExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;

import java.util.List;

/**
 * @author Brice Dutheil
 * @author Hamlet D'Arcy
 */
public class SplitIfIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.SplitIfIntention";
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
        return GroovyIntentionLocalize.intentionSplitIfDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionSplitIfBefore(),
            GroovyIntentionLocalize.intentionSplitIfAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.splitIfIntentionName();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement andElement, Project project, Editor editor) throws IncorrectOperationException {
        GrBinaryExpression binaryExpression = (GrBinaryExpression) andElement.getParent();
        GrIfStatement ifStatement = (GrIfStatement) binaryExpression.getParent();

        GrExpression leftOperand = binaryExpression.getLeftOperand();
        GrExpression rightOperand = binaryExpression.getRightOperand();

        GrStatement thenBranch = ifStatement.getThenBranch();

        assert thenBranch != null;
        assert rightOperand != null;
        GrStatement newSplittedIfs = GroovyPsiElementFactory.getInstance(project)
            .createStatementFromText(
                "if(" + leftOperand.getText() +
                    ") { \n" +
                    "  if(" + rightOperand.getText() + ")" +
                    thenBranch.getText() + "\n" +
                    "}"
            );

        ifStatement.replaceWithStatement(newSplittedIfs);
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> element.getParent() instanceof GrBinaryExpression binaryExpr
            && binaryExpr.getRightOperand() != null
            && binaryExpr.getParent() instanceof GrIfStatement ifStmt
            && ifStmt.getElseBranch() == null
            && "&&".equals(element.getText());
    }
}
