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
package org.jetbrains.plugins.groovy.impl.intentions.base;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.SingleFixIntentionTool;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.impl.intentions.utils.BoolUtils;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;


public abstract class Intention extends SingleFixIntentionTool {
    private final PsiElementPredicate predicate;

    /**
     * @noinspection AbstractMethodCallInConstructor, OverridableMethodCallInConstructor
     */
    protected Intention() {
        super();
        predicate = getElementPredicate();
    }

    @RequiredWriteAction
    protected void applyFix(IntentionContext context) {
        Project project = context.project();
        Editor editor = context.editor();
        PsiFile file = context.file();
        PsiElement element = findMatchingElement(file, editor);
        if (element == null) {
            return;
        }
        assert element.isValid() : element;
        processIntention(element, project, editor);
    }

    @RequiredWriteAction
    protected abstract void processIntention(@Nonnull PsiElement element, Project project, Editor editor)
        throws IncorrectOperationException;

    @Nonnull
    protected abstract PsiElementPredicate getElementPredicate();

    @RequiredWriteAction
    protected static void replaceExpressionWithNegatedExpressionString(@Nonnull String newExpression, @Nonnull GrExpression expression)
        throws IncorrectOperationException {
        GroovyPsiElementFactory factory = GroovyPsiElementFactory.getInstance(expression.getProject());

        GrExpression expressionToReplace = expression;
        String expString;
        if (BoolUtils.isNegated(expression)) {
            expressionToReplace = BoolUtils.findNegation(expression);
            expString = newExpression;
        }
        else {
            expString = "!(" + newExpression + ')';
        }
        GrExpression newCall = factory.createExpressionFromText(expString);
        assert expressionToReplace != null;
        expressionToReplace.replaceWithExpression(newCall, true);
    }

    @Nullable
    @RequiredReadAction
    PsiElement findMatchingElement(PsiFile file, Editor editor) {
        return CaretElementFinder.find(file, editor, predicate, this::isStopElement);
    }

    protected boolean isStopElement(PsiElement element) {
        return element instanceof PsiFile;
    }

    @Override
    @RequiredReadAction
    protected @Nullable LocalizeValue getFixName(IntentionContext context) {
        Editor editor = context.editor();
        PsiFile file = context.file();
        return findMatchingElement(file, editor) != null ? getName() : null;
    }

    @Override
    public boolean startInWriteAction() {
        return true;
    }

    @Nullable
    @Override
    public PsiElement getElementToMakeWritable(@Nonnull PsiFile currentFile) {
        // an intention which starts the write action itself changes the current file too
        return currentFile;
    }
}
