/*
 * Copyright 2000-2010 JetBrains s.r.o.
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
package org.jetbrains.plugins.groovy.impl.intentions.conversions;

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
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrClosableBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrNewExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.path.GrMethodCallExpression;

import java.util.List;

/**
 * @author Maxim.Medvedev
 */
public class ConvertJavaStyleArrayIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.ConvertJavaStyleArrayIntention";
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
        return GroovyIntentionLocalize.intentionConvertJavaStyleArrayDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionConvertJavaStyleArrayBefore(),
            GroovyIntentionLocalize.intentionConvertJavaStyleArrayAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.convertJavaStyleArrayIntentionName();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        GrClosableBlock block = ((GrMethodCallExpression) element).getClosureArguments()[0];
        String text = block.getText();
        int start = block.getLBrace().getStartOffsetInParent() + 1;
        int finish = block.getRBrace().getStartOffsetInParent();
        String newText = "[" + text.substring(start, finish) + "]";
        GrExpression newExpr = GroovyPsiElementFactory.getInstance(element.getProject()).createExpressionFromText(newText);
        ((GrMethodCallExpression) element).replaceWithStatement(newExpr);
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> {
            if (!(element instanceof GrMethodCallExpression callExpr)) {
                return false;
            }
            GrExpression expression = callExpr.getInvokedExpression();
            if (!(expression instanceof GrNewExpression newExpr)) {
                return false;
            }
            if (newExpr.getArrayCount() == 0) {
                return false;
            }

            if (callExpr.getArgumentList().getText().trim().length() > 0) {
                return false;
            }

            GrClosableBlock[] closureArguments = callExpr.getClosureArguments();
            if (closureArguments.length != 1) {
                return false;
            }
            GrClosableBlock block = closureArguments[0];
            return block.getLBrace() != null && block.getRBrace() != null;
        };
    }
}
