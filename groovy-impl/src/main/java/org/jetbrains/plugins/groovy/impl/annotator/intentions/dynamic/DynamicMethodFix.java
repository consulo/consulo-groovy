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
package org.jetbrains.plugins.groovy.impl.annotator.intentions.dynamic;

import com.intellij.java.language.psi.PsiType;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.groovy.localize.GroovyLocalize;
import consulo.language.editor.intention.LowPriorityAction;
import consulo.language.editor.intention.SyntheticIntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.impl.annotator.intentions.QuickfixUtil;
import org.jetbrains.plugins.groovy.impl.annotator.intentions.dynamic.ui.DynamicDialog;
import org.jetbrains.plugins.groovy.impl.annotator.intentions.dynamic.ui.DynamicElementSettings;
import org.jetbrains.plugins.groovy.impl.annotator.intentions.dynamic.ui.DynamicMethodDialog;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;

/**
 * @author Maxim.Medvedev
 */
public class DynamicMethodFix implements SyntheticIntentionAction, LowPriorityAction {
    private final GrReferenceExpression myReferenceExpression;
    private final String mySignature;

    public DynamicMethodFix(GrReferenceExpression referenceExpression, PsiType[] argumentTypes) {
        myReferenceExpression = referenceExpression;
        mySignature = calcSignature(argumentTypes);
    }

    @Nonnull
    @Override
    public LocalizeValue getText() {
        return GroovyLocalize.addDynamicMethod0(mySignature);
    }

    private String calcSignature(PsiType[] argTypes) {
        StringBuilder builder = new StringBuilder(" '").append(myReferenceExpression.getReferenceName());
        builder.append("(");

        for (int i = 0; i < argTypes.length; i++) {
            PsiType type = argTypes[i];

            if (i > 0) {
                builder.append(", ");
            }
            builder.append(type.getPresentableText());
        }
        builder.append(")");
        builder.append("' ");
        return builder.toString();
    }

    @Override
    @RequiredReadAction
    public boolean isAvailable(@Nonnull Project project, Editor editor, PsiFile psiFile) {
        return myReferenceExpression.isValid();
    }

    @Override
    @RequiredUIAccess
    public void invoke(@Nonnull Project project, Editor editor, PsiFile psiFile) throws IncorrectOperationException {
        DynamicDialog dialog = new DynamicMethodDialog(myReferenceExpression);
        dialog.show();
    }

    @RequiredUIAccess
    public void invoke(Project project) throws IncorrectOperationException {
        DynamicElementSettings settings = QuickfixUtil.createSettings(myReferenceExpression);
        DynamicManager.getInstance(project).addMethod(settings);
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }

    public GrReferenceExpression getReferenceExpression() {
        return myReferenceExpression;
    }

    @Nonnull
    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(@Nonnull Project project, @Nonnull Editor editor, @Nonnull PsiFile psiFile) {
        return new IntentionPreviewInfo.CustomDiff(
            GroovyFileType.GROOVY_FILE_TYPE,
            "",
            "Object " + myReferenceExpression.getReferenceName() + "()"
        );
    }
}
