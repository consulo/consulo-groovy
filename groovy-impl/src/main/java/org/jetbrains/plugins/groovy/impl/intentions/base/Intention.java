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

import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.codeEditor.SelectionModel;
import consulo.document.util.TextRange;
import consulo.language.editor.intention.IntentionAction;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.impl.intentions.utils.BoolUtils;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyRefactoringUtil;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFileBase;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;


public abstract class Intention implements IntentionAction {
    @SafeFieldForPreview
    private final PsiElementPredicate predicate;

    /**
     * @noinspection AbstractMethodCallInConstructor, OverridableMethodCallInConstructor
     */
    protected Intention() {
        super();
        predicate = getElementPredicate();
    }

    @RequiredWriteAction
    public void invoke(@Nonnull Project project, Editor editor, PsiFile file) throws IncorrectOperationException {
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
    PsiElement findMatchingElement(PsiFile file, Editor editor) {
        if (!(file instanceof GroovyFileBase)) {
            return null;
        }

        SelectionModel selectionModel = editor.getSelectionModel();
        if (selectionModel.hasSelection()) {
            TextRange selectionRange = new TextRange(selectionModel.getSelectionStart(), selectionModel.getSelectionEnd());
            PsiElement element = GroovyRefactoringUtil
                .findElementInRange(file, selectionModel.getSelectionStart(), selectionModel.getSelectionEnd(), PsiElement.class);
            while (element != null && element.getTextRange() != null && selectionRange.contains(element.getTextRange())) {
                if (predicate.satisfiedBy(element)) {
                    return element;
                }
                element = element.getParent();
            }
        }

        int position = editor.getCaretModel().getOffset();
        PsiElement element = file.findElementAt(position);
        while (element != null) {
            if (predicate.satisfiedBy(element)) {
                return element;
            }
            if (isStopElement(element)) {
                break;
            }
            element = element.getParent();
        }

        element = file.findElementAt(position - 1);
        while (element != null) {
            if (predicate.satisfiedBy(element)) {
                return element;
            }
            if (isStopElement(element)) {
                return null;
            }
            element = element.getParent();
        }

        return null;
    }

    protected boolean isStopElement(PsiElement element) {
        return element instanceof PsiFile;
    }

    @Override
    public boolean isAvailable(@Nonnull Project project, Editor editor, PsiFile file) {
        return findMatchingElement(file, editor) != null;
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
