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
import consulo.util.collection.ArrayUtil;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.codeInspection.utils.ControlFlowUtils;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.psi.GrControlFlowOwner;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrBlockStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrIfStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrCodeBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrOpenBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrParenthesizedExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrUnaryExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.path.GrCallExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.util.GrStatementOwner;
import org.jetbrains.plugins.groovy.lang.psi.controlFlow.Instruction;
import org.jetbrains.plugins.groovy.lang.psi.controlFlow.impl.IfEndInstruction;

import java.util.List;

/**
 * @author Niels Harremoes
 */
public class InvertIfIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.InvertIfIntention";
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
        return GroovyIntentionLocalize.intentionInvertIfDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionInvertIfBefore(),
            GroovyIntentionLocalize.intentionInvertIfAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.invertIfIntentionName();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        PsiElement parent = element.getParent();

        if (!"if".equals(element.getText()) || !(parent instanceof GrIfStatement)) {
            throw new IncorrectOperationException("Not invoked on an if");
        }
        GrIfStatement parentIf = (GrIfStatement) parent;
        GroovyPsiElementFactory groovyPsiElementFactory = GroovyPsiElementFactory.getInstance(project);


        GrExpression condition = parentIf.getCondition();
        if (condition == null) {
            throw new IncorrectOperationException("Invoked on an if with empty condition");
        }

        GrExpression negatedCondition = null;
        if (condition instanceof GrUnaryExpression) {
            GrUnaryExpression unaryCondition = (GrUnaryExpression) condition;
            if ("!".equals(unaryCondition.getOperationToken().getText())) {
                negatedCondition = stripParenthesis(unaryCondition.getOperand());
            }
        }

        if (negatedCondition == null) {
            // Now check whether this is a simple expression
            condition = stripParenthesis(condition);
            String negatedExpressionText;
            if (condition instanceof GrCallExpression || condition instanceof GrReferenceExpression) {
                negatedExpressionText = "!" + condition.getText();
            }
            else {
                negatedExpressionText = "!(" + condition.getText() + ")";
            }
            negatedCondition = groovyPsiElementFactory.createExpressionFromText(negatedExpressionText, parentIf);
        }


        GrStatement thenBranch = parentIf.getThenBranch();
        boolean thenIsNotEmpty = isNotEmpty(thenBranch);

        String newIfText = "if (" + negatedCondition.getText() + ") {}";
        if (thenIsNotEmpty) {
            newIfText += " else {}";
        }

        GrIfStatement newIf = (GrIfStatement) groovyPsiElementFactory.createStatementFromText(newIfText, parentIf.getContext());
        generateElseBranchTextAndRemoveTailStatements(parentIf, newIf);

        if (thenIsNotEmpty) {
            GrStatement elseBranch = newIf.getElseBranch();
            assert elseBranch != null;
            elseBranch.replaceWithStatement(thenBranch);
        }

        parentIf.replace(newIf);
    }

    private static boolean isNotEmpty(@Nullable GrStatement thenBranch) {
        return thenBranch != null &&
            !(thenBranch instanceof GrBlockStatement && ((GrBlockStatement) thenBranch).getBlock().getStatements().length == 0);
    }

    @RequiredWriteAction
    private static void generateElseBranchTextAndRemoveTailStatements(@Nonnull GrIfStatement ifStatement, @Nonnull GrIfStatement newIf) {
        GrStatement thenBranch = newIf.getThenBranch();
        assert thenBranch != null;

        GrStatement elseBranch = ifStatement.getElseBranch();
        if (elseBranch != null) {
            thenBranch.replaceWithStatement(elseBranch);
            return;
        }

        PsiElement parent = ifStatement.getParent();
        if (!(parent instanceof GrStatementOwner)) {
            return;
        }

        if (!isTailAfterIf(ifStatement, ((GrStatementOwner) parent))) {
            return;
        }

        PsiElement start = ifStatement.getNextSibling();
        PsiElement end = parent instanceof GrCodeBlock ? ((GrCodeBlock) parent).getRBrace().getPrevSibling() : parent.getLastChild();

        GrOpenBlock block = ((GrBlockStatement) thenBranch).getBlock();
        block.addRangeAfter(start, end, block.getLBrace());
        parent.deleteChildRange(start, end);
    }

    private static boolean isTailAfterIf(@Nonnull GrIfStatement ifStatement, @Nonnull GrStatementOwner owner) {
        GrControlFlowOwner flowOwner = ControlFlowUtils.findControlFlowOwner(ifStatement);
        if (flowOwner == null) {
            return false;
        }

        Instruction[] flow = flowOwner.getControlFlow();

        GrStatement[] statements = owner.getStatements();
        int index = ArrayUtil.find(statements, ifStatement);
        if (index == statements.length - 1) {
            return false;
        }

        GrStatement then = ifStatement.getThenBranch();

        for (Instruction i : flow) {
            PsiElement element = i.getElement();
            if (element == null || !PsiTreeUtil.isAncestor(then, element, true)) {
                continue;
            }

            for (Instruction succ : i.allSuccessors()) {
                if (succ instanceof IfEndInstruction) {
                    return false;
                }
            }
        }

        return true;
    }

    @Nonnull
    private static GrExpression stripParenthesis(GrExpression operand) {
        while (operand instanceof GrParenthesizedExpression) {
            GrExpression innerExpression = ((GrParenthesizedExpression) operand).getOperand();
            if (innerExpression == null) {
                break;
            }
            operand = innerExpression;
        }
        return operand;
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> {
            PsiElement parent = element.getParent();
            if (!(parent instanceof GrIfStatement)) {
                return false;
            }
            if (((GrIfStatement) parent).getCondition() == null) {
                return false;
            }
            if (!"if".equals(element.getText())) {
                return false;
            }

            return true;
        };
    }
}
