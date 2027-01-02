/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
import org.jetbrains.plugins.groovy.impl.intentions.utils.ConditionalUtils;
import org.jetbrains.plugins.groovy.intentions.utils.ParenthesesUtils;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrIfStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.impl.PsiImplUtil;

import java.util.List;

public class MergeIfAndIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.MergeIfAndIntention";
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
        return GroovyIntentionLocalize.intentionMergeIfAndDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionMergeIfAndBefore(),
            GroovyIntentionLocalize.intentionMergeIfAndAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.mergeIfAndIntentionName();
    }

    @Nonnull
    @Override
    public PsiElementPredicate getElementPredicate() {
        return new MergeIfAndPredicate();
    }

    @Override
    @RequiredWriteAction
    public void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        GrIfStatement parentStatement = (GrIfStatement) element;
        GrStatement parentThenBranch = parentStatement.getThenBranch();
        GrIfStatement childStatement = (GrIfStatement) ConditionalUtils.stripBraces(parentThenBranch);

        GrExpression childCondition = childStatement.getCondition();
        String childConditionText;
        if (ParenthesesUtils.getPrecedence(childCondition) > ParenthesesUtils.AND_PRECEDENCE) {
            childConditionText = '(' + childCondition.getText() + ')';
        }
        else {
            childConditionText = childCondition.getText();
        }

        GrExpression parentCondition = parentStatement.getCondition();
        String parentConditionText;
        if (ParenthesesUtils.getPrecedence(parentCondition) > ParenthesesUtils.AND_PRECEDENCE) {
            parentConditionText = '(' + parentCondition.getText() + ')';
        }
        else {
            parentConditionText = parentCondition.getText();
        }

        GrStatement childThenBranch = childStatement.getThenBranch();
        String statement = "if(" + parentConditionText + "&&" + childConditionText + ')' + childThenBranch.getText();
        PsiImplUtil.replaceStatement(statement, parentStatement);
    }
}
