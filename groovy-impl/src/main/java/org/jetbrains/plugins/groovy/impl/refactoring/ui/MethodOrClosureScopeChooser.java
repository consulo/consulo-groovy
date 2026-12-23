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
package org.jetbrains.plugins.groovy.impl.refactoring.ui;

import com.intellij.java.impl.refactoring.ui.MethodCellRenderer;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyRefactoringLocalize;
import consulo.language.editor.refactoring.introduce.IntroduceScopeChooserPopup;
import consulo.language.psi.PsiElement;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.JetgroovyIcons;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrParameterListOwner;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrAssignmentExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * @author Max Medvedev
 */
public class MethodOrClosureScopeChooser {
    private MethodOrClosureScopeChooser() {
    }

    /**
     * Shows the scopes in the editor.
     *
     * @param callback is invoked if any scope was chosen. The first arg is this scope and the second arg is a psielement to search
     *                 for (super method of chosen method or variable if the scope is a closure)
     */
    @RequiredUIAccess
    public static void show(
        List<? extends GrParameterListOwner> scopes,
        Editor editor,
        BiConsumer<GrParameterListOwner, PsiElement> callback
    ) {
        IntroduceScopeChooserPopup.<GrParameterListOwner>create(editor, scopes)
            .title(GroovyRefactoringLocalize.parameterListOwnerChooserTitle())
            .renderer((scope, presentation) -> {
                if (scope instanceof GrMethod method) {
                    MethodCellRenderer.render(method, presentation);
                }
                else {
                    presentation.withIcon(JetgroovyIcons.Groovy.Groovy_16x16);
                    presentation.append("{...}");
                }
            })
            .highlightRange(PsiElement::getTextRange)
            .checkBox(
                scope -> scope instanceof GrMethod
                    ? GroovyRefactoringLocalize.changeBaseMethodLabel()
                    : GroovyRefactoringLocalize.changeUsagesLabel(),
                scope -> scope instanceof GrMethod method ? method.findDeepestSuperMethod() != null : findVariableToUse(scope) != null
            )
            .show((toSearchIn, checked) -> {
                PsiElement toSearchFor;
                if (toSearchIn instanceof GrMethod method) {
                    toSearchFor = checked ? method.findDeepestSuperMethod() : method;
                }
                else {
                    toSearchFor = checked ? toSearchIn.getParent() : null;
                }
                callback.accept(toSearchIn, toSearchFor);
            });
    }

    @Nullable
    @RequiredReadAction
    public static GrVariable findVariableToUse(@Nonnull GrParameterListOwner owner) {
        PsiElement parent = owner.getParent();
        if (parent instanceof GrVariable variable) {
            return variable;
        }
        if (parent instanceof GrAssignmentExpression assignment
            && assignment.getRValue() == owner
            && assignment.getOperationToken() == GroovyTokenTypes.mASSIGN
            && assignment.getLValue() instanceof GrReferenceExpression lRef
            && lRef.resolve() instanceof GrVariable variable) {
            return variable;
        }
        return null;
    }
}
