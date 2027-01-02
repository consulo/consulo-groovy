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
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.project.Project;
import org.jspecify.annotations.Nullable;

/**
 * A fix of a highlighting which finds its element at the caret, the way {@link Intention} does.
 */
public abstract class CaretElementFix implements LocalQuickFix {
    @Override
    @RequiredWriteAction
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        Editor editor = descriptor.getEditor();
        PsiElement element = editor == null ? null : findElement(descriptor.getFile(), editor);
        if (element != null) {
            processIntention(element, project, editor);
        }
    }

    @RequiredReadAction
    private @Nullable PsiElement findElement(PsiFile file, Editor editor) {
        return CaretElementFinder.find(file, editor, getElementPredicate(), this::isStopElement);
    }

    @Override
    @RequiredReadAction
    public boolean isAvailable(ProblemDescriptor descriptor) {
        Editor editor = descriptor.getEditor();
        return editor != null && findElement(descriptor.getFile(), editor) != null;
    }

    @RequiredWriteAction
    protected abstract void processIntention(PsiElement element, Project project, Editor editor) throws IncorrectOperationException;

    protected abstract PsiElementPredicate getElementPredicate();

    protected boolean isStopElement(PsiElement element) {
        return element instanceof PsiFile;
    }

    @Override
    public @Nullable PsiElement getElementToMakeWritable(PsiFile currentFile) {
        // a fix which starts the write action itself changes the current file too
        return currentFile;
    }
}
