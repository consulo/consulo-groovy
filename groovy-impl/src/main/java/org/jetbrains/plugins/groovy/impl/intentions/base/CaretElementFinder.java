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
import consulo.codeEditor.Editor;
import consulo.codeEditor.SelectionModel;
import consulo.document.util.TextRange;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyRefactoringUtil;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFileBase;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Finds the element which an intention or a fix works on: in the selection, or up from the caret.
 */
final class CaretElementFinder {
    private CaretElementFinder() {
    }

    /**
     * @param stop the search does not go above the element which it accepts
     */
    @RequiredReadAction
    static @Nullable PsiElement find(PsiFile file, Editor editor, PsiElementPredicate predicate, Predicate<PsiElement> stop) {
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
            if (stop.test(element)) {
                break;
            }
            element = element.getParent();
        }

        element = file.findElementAt(position - 1);
        while (element != null) {
            if (predicate.satisfiedBy(element)) {
                return element;
            }
            if (stop.test(element)) {
                return null;
            }
            element = element.getParent();
        }

        return null;
    }
}
