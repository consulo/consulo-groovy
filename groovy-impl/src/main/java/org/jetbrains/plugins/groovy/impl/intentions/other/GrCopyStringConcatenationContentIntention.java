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
package org.jetbrains.plugins.groovy.impl.intentions.other;

import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.CopyPasteManager;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrBinaryExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrLiteral;

import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.util.List;

/**
 * @author Max Medvedev
 */
public class GrCopyStringConcatenationContentIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.GrCopyStringConcatenationContentIntention";
    }

    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{GroovyIntentionLocalize.intentionGroupGroovyOther()};
    }

    @Override
    public LocalizeValue getDescription() {
        return GroovyIntentionLocalize.intentionGrCopyStringConcatenationContentDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionGrCopyStringConcatenationContentBefore(),
            GroovyIntentionLocalize.intentionGrCopyStringConcatenationContentAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.grCopyStringConcatenationContentIntentionName();
    }

    @Override
    @RequiredUIAccess
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        StringBuilder buffer = new StringBuilder();
        getValue(element, buffer);

        Transferable contents = new StringSelection(buffer.toString());
        CopyPasteManager.getInstance().setContents(contents);
    }

    @RequiredReadAction
    private static void getValue(PsiElement element, StringBuilder buffer) {
        if (element instanceof GrLiteral literal) {
            buffer.append(literal.getValue());
        }
        else if (element instanceof GrBinaryExpression binaryExpr) {
            getValue(binaryExpr.getLeftOperand(), buffer);
            getValue(binaryExpr.getRightOperand(), buffer);
        }
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new PsiElementPredicate() {
            @Override
            @RequiredReadAction
            public boolean satisfiedBy(PsiElement element) {
                if (element instanceof GrLiteral literal && literal.getValue() instanceof String) {
                    return true;
                }

                return element instanceof GrBinaryExpression binaryExpr
                    && binaryExpr.getOperationTokenType() == GroovyTokenTypes.mPLUS
                    && satisfiedBy(binaryExpr.getLeftOperand())
                    && satisfiedBy(binaryExpr.getRightOperand());
            }
        };
    }

    @Nonnull
    @Override
    @RequiredReadAction
    protected IntentionPreviewInfo generatePreview(IntentionContext previewContext) {
        return IntentionPreviewInfo.EMPTY;
    }
}
