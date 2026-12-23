// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
/*
 * Copyright 2013-2026 consulo.io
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
package org.jetbrains.plugins.groovy.impl.refactoring.introduce;

import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.SmartTypePointer;
import com.intellij.java.language.psi.SmartTypePointerManager;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.document.RangeMarker;
import consulo.language.editor.refactoring.introduce.inplace.AbstractInplaceIntroducer;
import consulo.language.editor.refactoring.introduce.inplace.OccurrencesChooser;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiUtilCore;
import consulo.language.psi.SmartPointerManager;
import consulo.language.psi.SmartPsiElementPointer;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.ContainerUtil;
import consulo.util.lang.Comparing;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrCall;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrNewExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrParenthesizedExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.path.GrMethodCallExpression;
import org.jetbrains.plugins.groovy.lang.psi.impl.PsiImplUtil;
import org.jetbrains.plugins.groovy.refactoring.introduce.StringPartInfo;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * @author Max Medvedev
 * @since 2013-10-28
 */
public abstract class GrAbstractInplaceIntroducer<Settings extends GrIntroduceSettings>
    extends AbstractInplaceIntroducer<GrVariable, PsiElement> {

    private @Nullable SmartTypePointer myTypePointer;
    private final OccurrencesChooser.ReplaceChoice myReplaceChoice;

    private @Nullable RangeMarker myVarMarker;
    private final PsiFile myFile;

    private final GrIntroduceContext myContext;

    @RequiredUIAccess
    public GrAbstractInplaceIntroducer(String title, OccurrencesChooser.ReplaceChoice replaceChoice, GrIntroduceContext context) {
        super(context.getProject(), context.getEditor(), context.getExpression(), context.getVar(), context.getOccurrences(), title,
            GroovyFileType.INSTANCE);
        myReplaceChoice = replaceChoice;
        myContext = context;
        myFile = context.getPlace().getContainingFile();
    }

    public GrIntroduceContext getContext() {
        return myContext;
    }

    @Override
    public void setReplaceAllOccurrences(boolean allOccurrences) {
        throw new IncorrectOperationException("don't invoke this method");
    }

    @Override
    @RequiredWriteAction
    public @Nullable GrExpression restoreExpression(PsiFile containingFile, GrVariable variable, RangeMarker marker,
                                                    @Nullable String exprText) {
        if (exprText == null) {
            return null;
        }
        if (!variable.isValid()) {
            return null;
        }
        PsiElement refVariableElement = containingFile.findElementAt(marker.getStartOffset());
        PsiElement refVariableElementParent = refVariableElement != null ? refVariableElement.getParent() : null;
        GrExpression expression;
        if (refVariableElementParent instanceof GrNewExpression e
            && refVariableElement.getNode().getElementType() == GroovyTokenTypes.kNEW) {
            expression = e;
        }
        else if (refVariableElementParent instanceof GrParenthesizedExpression p) {
            expression = p.getOperand();
        }
        else {
            expression = PsiTreeUtil.getParentOfType(refVariableElement, GrReferenceExpression.class);
        }
        if (expression instanceof GrReferenceExpression ref) {
            String name = ref.getReferenceName();
            if (ref.resolve() == variable || Comparing.strEqual(variable.getName(), name) || Comparing.strEqual(exprText, name)) {
                GrExpression newExpression = GroovyPsiElementFactory.getInstance(myProject).createExpressionFromText(exprText, variable);
                return (GrExpression) ref.replace(newExpression);
            }
        }
        if (expression == null) {
            expression = PsiTreeUtil.getParentOfType(refVariableElement, GrExpression.class);
        }
        while (expression instanceof GrReferenceExpression || expression instanceof GrCall) {
            PsiElement parent = expression.getParent();
            if (parent instanceof GrMethodCallExpression) {
                if (parent.getText().equals(exprText)) {
                    return (GrExpression) parent;
                }
            }
            if (parent instanceof GrExpression e) {
                expression = e;
                if (expression.getText().equals(exprText)) {
                    return expression;
                }
            }
            else if (expression instanceof GrReferenceExpression) {
                return null;
            }
            else {
                break;
            }
        }
        if (expression != null && expression.isValid() && expression.getText().equals(exprText)) {
            return expression;
        }

        if (refVariableElementParent instanceof GrExpression e && refVariableElementParent.getText().equals(exprText)) {
            return e;
        }

        return null;
    }

    @Override
    @RequiredUIAccess
    protected void updateTitle(@Nullable GrVariable variable, String value) {
        if (variable == null) {
            super.updateTitle(variable, value);
        }
        else {
            String variableText = variable.getParent().getText();
            PsiElement identifier = variable.getNameIdentifierGroovy();
            int startOffsetInParent = identifier.getStartOffsetInParent() + variable.getStartOffsetInParent();
            setPreviewText(
                variableText.substring(0, startOffsetInParent) + value +
                    variableText.substring(startOffsetInParent + identifier.getTextLength())
            );
            revalidate();
        }
    }

    @Override
    @RequiredUIAccess
    protected void updateTitle(@Nullable GrVariable variable) {
        if (variable == null) {
            return;
        }
        setPreviewText(variable.getParent().getText());
        revalidate();
    }

    @Override
    @RequiredReadAction
    protected @Nullable PsiElement getNameIdentifier() {
        return ((GrVariable) myElementToRename).getNameIdentifierGroovy();
    }

    @Override
    @RequiredReadAction
    protected @Nullable GrVariable getVariable() {
        if (myVarMarker == null) {
            return null;
        }

        int offset = myVarMarker.getStartOffset();
        PsiElement at = myFile.findElementAt(offset);
        GrVariable var = PsiTreeUtil.getParentOfType(at, GrVariable.class);
        return var;
    }

    @Override
    protected void performIntroduce() {
        runRefactoring(new IntroduceContextAdapter(), getSettings(), true);
    }

    @RequiredUIAccess
    protected PsiElement[] restoreOccurrences() {
        return PsiUtilCore.toPsiElementArray(ContainerUtil.map(
            getOccurrenceMarkers(),
            marker -> PsiImplUtil.findElementInRange(myFile, marker.getStartOffset(), marker.getEndOffset(), GrExpression.class)
        ));
    }

    @Override
    protected @Nullable GrVariable createFieldToStartTemplateOn(boolean replaceAll, String[] names) {
        Settings settings = getInitialSettingsForInplace(myContext, myReplaceChoice, names);
        if (settings == null) {
            return null;
        }

        GrVariable var = runRefactoring(myContext, settings, false);
        if (var != null) {
            myVarMarker = myContext.getEditor().getDocument().createRangeMarker(var.getTextRange());
        }
        return var;
    }

    protected abstract @Nullable GrVariable runRefactoring(GrIntroduceContext context, Settings settings, boolean processUsages);

    protected final @Nullable GrVariable refactorInWriteAction(Supplier<? extends @Nullable GrVariable> computable) {
        SmartPsiElementPointer<GrVariable> pointer = Application.get().runWriteAction(() -> {
            GrVariable var = computable.get();
            return var != null ? SmartPointerManager.getInstance(myProject).createSmartPsiElementPointer(var) : null;
        });
        return pointer != null ? pointer.getElement() : null;
    }

    protected abstract @Nullable Settings getInitialSettingsForInplace(GrIntroduceContext context,
                                                                       OccurrencesChooser.ReplaceChoice choice,
                                                                       String[] names);

    @Override
    public boolean isReplaceAllOccurrences() {
        return myReplaceChoice != OccurrencesChooser.ReplaceChoice.NO;
    }

    protected abstract Settings getSettings();

    @Override
    @RequiredUIAccess
    protected void restoreState(GrVariable psiField) {
        PsiType declaredType = psiField.getDeclaredType();
        myTypePointer = declaredType != null ? SmartTypePointerManager.getInstance(myProject).createSmartTypePointer(declaredType) : null;
        super.restoreState(psiField);
    }

    protected @Nullable PsiType getSelectedType() {
        return myTypePointer != null ? myTypePointer.getType() : null;
    }

    private class IntroduceContextAdapter implements GrIntroduceContext {
        @Override
        public Project getProject() {
            return myProject;
        }

        @Override
        public Editor getEditor() {
            return myEditor;
        }

        @Override
        public @Nullable GrExpression getExpression() {
            return (GrExpression) getExpr();
        }

        @Override
        @RequiredReadAction
        public @Nullable GrVariable getVar() {
            return getLocalVariable();
        }

        @Override
        public @Nullable StringPartInfo getStringPart() {
            return null;
        }

        @Override
        @RequiredUIAccess
        public PsiElement[] getOccurrences() {
            return restoreOccurrences();
        }

        @Override
        public PsiElement getScope() {
            return myScope;
        }

        @Override
        @RequiredReadAction
        public PsiElement getPlace() {
            GrExpression expression = getExpression();
            return expression != null ? expression : getLocalVariable();
        }
    }
}
