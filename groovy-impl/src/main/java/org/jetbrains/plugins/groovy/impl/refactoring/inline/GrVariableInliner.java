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
package org.jetbrains.plugins.groovy.impl.refactoring.inline;

import com.intellij.java.language.psi.PsiSubstitutor;
import com.intellij.java.language.psi.util.PsiFormatUtil;
import com.intellij.java.language.psi.util.PsiFormatUtilBase;
import consulo.codeEditor.Editor;
import consulo.fileEditor.FileEditorManager;
import consulo.groovy.impl.localize.GroovyRefactoringLocalize;
import consulo.language.editor.refactoring.inline.InlineHandler;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.UsageInfo;
import consulo.util.collection.MultiMap;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyRefactoringUtil;
import org.jetbrains.plugins.groovy.lang.psi.api.GroovyResolveResult;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrField;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrAssignmentExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrCall;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrAccessorMethod;

import static org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil.LOG;
import static org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil.skipParentheses;

/**
 * @author Max Medvedev
 */
public class GrVariableInliner implements InlineHandler.Inliner {
    private final GrExpression myTempExpr;

    public GrVariableInliner(GrVariable variable, InlineHandler.Settings settings) {
        GrExpression initializer;
        if (settings instanceof InlineLocalVarSettings) {
            initializer = ((InlineLocalVarSettings) settings).getInitializer();
        }
        else {
            initializer = variable.getInitializerGroovy();
            LOG.assertTrue(initializer != null);
        }
        myTempExpr = (GrExpression) skipParentheses(initializer, false);
    }

    @Nullable
    public MultiMap<PsiElement, LocalizeValue> getConflicts(@Nonnull PsiReference reference, @Nonnull PsiElement referenced) {
        MultiMap<PsiElement, LocalizeValue> conflicts = new MultiMap<>();
        GrExpression expr = (GrExpression) reference.getElement();
        if (expr.getParent() instanceof GrAssignmentExpression) {
            GrAssignmentExpression parent = (GrAssignmentExpression) expr.getParent();
            if (expr.equals(parent.getLValue())) {
                conflicts.putValue(expr, GroovyRefactoringLocalize.localVaraibleIsLvalue());
            }
        }

        if ((referenced instanceof GrAccessorMethod || referenced instanceof GrField) && expr instanceof GrReferenceExpression) {
            GroovyResolveResult resolveResult = ((GrReferenceExpression) expr).advancedResolve();
            if (resolveResult.getElement() instanceof GrAccessorMethod && !resolveResult.isInvokedOnProperty()) {
                PsiElement parent = expr.getParent();
                if (!(parent instanceof GrCall && parent instanceof GrExpression)) {
                    conflicts.putValue(
                        expr,
                        GroovyRefactoringLocalize.referenceToAccessor0IsUsed(CommonRefactoringUtil.htmlEmphasize(PsiFormatUtil.formatMethod(
                            (GrAccessorMethod) resolveResult.getElement(),
                            PsiSubstitutor.EMPTY,
                            PsiFormatUtilBase.SHOW_NAME | PsiFormatUtilBase.SHOW_PARAMETERS,
                            PsiFormatUtilBase.SHOW_TYPE
                        )))
                    );
                }
            }
        }

        return conflicts;
    }

    public void inlineUsage(@Nonnull UsageInfo usage, @Nonnull PsiElement referenced) {
        GrExpression newExpr = inlineReference(usage, referenced, myTempExpr);
        if (newExpr != null) {
            highlightInlined(usage.getProject(), new PsiElement[]{newExpr});
        }
    }

    /**
     * @return the expression the reference was replaced with, to be {@link #highlightInlined highlighted}, or {@code null} when
     * nothing was replaced
     */
    @Nullable
    static GrExpression inlineReference(UsageInfo usage, PsiElement referenced, GrExpression initializer) {
        if (initializer == null) {
            return null;
        }

        GrExpression exprToBeReplaced = (GrExpression) usage.getElement();
        if (exprToBeReplaced == null) {
            return null;
        }

        if ((referenced instanceof GrAccessorMethod || referenced instanceof GrField) && exprToBeReplaced instanceof GrReferenceExpression) {
            GroovyResolveResult resolveResult = ((GrReferenceExpression) exprToBeReplaced).advancedResolve();
            if (resolveResult.getElement() instanceof GrAccessorMethod && !resolveResult.isInvokedOnProperty()) {
                PsiElement parent = exprToBeReplaced.getParent();
                if (parent instanceof GrCall && parent instanceof GrExpression) {
                    exprToBeReplaced = (GrExpression) parent;
                }
                else {
                    return null;
                }
            }
        }

        return exprToBeReplaced.replaceWithExpression((GrExpression) initializer.copy(), true);
    }

    @RequiredUIAccess
    static void highlightInlined(Project project, PsiElement[] inlined) {
        Editor editor = FileEditorManager.getInstance(project).getSelectedTextEditor();
        GroovyRefactoringUtil.highlightOccurrences(project, editor, inlined);
    }
}
