/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package org.jetbrains.plugins.groovy.impl.annotator.intentions;

import com.intellij.java.impl.ide.util.SuperMethodWarningUtil;
import com.intellij.java.impl.refactoring.changeSignature.JavaChangeSignatureDialog;
import com.intellij.java.impl.refactoring.changeSignature.ParameterInfoImpl;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.util.PsiTypesUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.groovy.localize.GroovyLocalize;
import consulo.language.editor.intention.SyntheticIntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.impl.refactoring.changeSignature.GrChangeSignatureDialog;
import org.jetbrains.plugins.groovy.impl.refactoring.changeSignature.GrMethodDescriptor;
import org.jetbrains.plugins.groovy.impl.refactoring.changeSignature.GrParameterInfo;
import org.jetbrains.plugins.groovy.impl.refactoring.convertToJava.GroovyToJavaGenerator;
import org.jetbrains.plugins.groovy.impl.refactoring.ui.MethodOrClosureScopeChooser;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.expectedTypes.GroovyExpectedTypesProvider;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.TypesUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * @author Max Medvedev
 */
public class CreateParameterFromUsageFix extends Intention implements SyntheticIntentionAction {
    private final String myName;

    public CreateParameterFromUsageFix(GrReferenceExpression ref) {
        myName = ref.getReferenceName();
    }

    @Nonnull
    @Override
    public LocalizeValue getText() {
        return GroovyLocalize.createParameterFromUsage(myName);
    }

    @Override
    @RequiredUIAccess
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        if (element instanceof GrReferenceExpression referenceExpression) {
            findScope(referenceExpression, editor, project);
        }
    }

    @Override
    protected boolean isStopElement(PsiElement element) {
        return element instanceof GrExpression;
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> element instanceof GrReferenceExpression;
    }

    @RequiredUIAccess
    private void findScope(@Nonnull GrReferenceExpression ref, @Nonnull Editor editor, Project project) {
        PsiElement place = ref;
        List<GrMethod> scopes = new ArrayList<>();
        while (true) {
            GrMethod parent = PsiTreeUtil.getParentOfType(place, GrMethod.class);
            if (parent == null) {
                break;
            }
            scopes.add(parent);
            place = parent;
        }

        if (scopes.size() == 1) {
            GrMethod owner = scopes.get(0);
            SuperMethodWarningUtil.checkSuperMethodAsync(owner, RefactoringLocalize.toRefactor())
                .whenCompleteAsync((toSearchFor, error) -> {
                    //if it is null, refactoring was canceled
                    if (toSearchFor != null) {
                        showDialog(toSearchFor, ref, project);
                    }
                }, UIAccess.current());
        }
        else if (scopes.size() > 1) {
            MethodOrClosureScopeChooser.show(scopes, editor, (owner, element) -> showDialog((PsiMethod) owner, ref, project));
        }
    }

    private static void showDialog(PsiMethod method, GrReferenceExpression ref, Project project) {
        project.getApplication().invokeLater(() -> {
            if (project.isDisposed()) {
                return;
            }

            String name = ref.getReferenceName();
            List<PsiType> types = GroovyExpectedTypesProvider.getDefaultExpectedTypes(ref);

            PsiType unboxed = types.isEmpty() ? null : TypesUtil.unboxPrimitiveTypeWrapper(types.get(0));
            @Nonnull PsiType type = unboxed != null ? unboxed : PsiType.getJavaLangObject(ref.getManager(), ref.getResolveScope());

            if (method instanceof GrMethod grMethod) {
                GrMethodDescriptor descriptor = new GrMethodDescriptor(grMethod);
                GrChangeSignatureDialog dialog = new GrChangeSignatureDialog(project, descriptor, true, ref);

                List<GrParameterInfo> parameters = dialog.getParameters();
                parameters.add(createParameterInfo(name, type));
                dialog.setParameterInfos(parameters);
                dialog.showAsync();
            }
            else if (method != null) {
                JavaChangeSignatureDialog dialog = new JavaChangeSignatureDialog(project, method, false, ref);
                List<ParameterInfoImpl> parameterInfos = new ArrayList<>(Arrays.asList(ParameterInfoImpl.fromMethod(method)));
                ParameterInfoImpl parameterInfo =
                    new ParameterInfoImpl(-1, name, type, PsiTypesUtil.getDefaultValueOfType(type), false);
                if (!method.isVarArgs()) {
                    parameterInfos.add(parameterInfo);
                }
                else {
                    parameterInfos.add(parameterInfos.size() - 1, parameterInfo);
                }
                dialog.setParameterInfos(parameterInfos);
                dialog.showAsync();
            }
        });
    }

    private static GrParameterInfo createParameterInfo(String name, PsiType type) {
        String notNullName = name != null ? name : "";
        String defaultValueText = GroovyToJavaGenerator.getDefaultValueText(type.getCanonicalText());
        return new GrParameterInfo(notNullName, defaultValueText, "", type, -1, false);
    }

    @Override
    public boolean startInWriteAction() {
        return true;
    }

    @Nonnull
    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(@Nonnull Project project, @Nonnull Editor editor, @Nonnull PsiFile psiFile) {
        PsiElement at = psiFile.findElementAt(editor.getCaretModel().getOffset());
        GrMethod method = PsiTreeUtil.getParentOfType(at, GrMethod.class);
        if (method == null || myName == null) {
            return IntentionPreviewInfo.EMPTY;
        }
        GrMethod copy = (GrMethod) method.copy();
        copy.getParameterList().add(GroovyPsiElementFactory.getInstance(project).createParameter(myName, "Object", null));
        return new IntentionPreviewInfo.CustomDiff(GroovyFileType.GROOVY_FILE_TYPE, method.getText(), copy.getText());
    }
}
