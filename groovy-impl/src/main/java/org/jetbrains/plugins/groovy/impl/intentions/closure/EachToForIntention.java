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
package org.jetbrains.plugins.groovy.impl.intentions.closure;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.ApplicationManager;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.preview.IntentionPreviewUtils;
import consulo.language.editor.refactoring.rename.inplace.VariableInplaceRenamer;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.auxiliary.modifiers.GrModifier;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrForStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.arguments.GrArgumentList;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrClosableBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.clauses.GrForClause;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.path.GrMethodCallExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameter;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameterList;
import org.jetbrains.plugins.groovy.lang.psi.impl.PsiImplUtil;

import java.util.List;

/**
 * @author Maxim.Medvedev
 */
public class EachToForIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.EachToForIntention";
    }

    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{GroovyIntentionLocalize.intentionGroupClosures()};
    }

    @Override
    public LocalizeValue getDescription() {
        return GroovyIntentionLocalize.intentionEachToForDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionEachToForBefore(),
            GroovyIntentionLocalize.intentionEachToForAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.eachToForIntentionName();
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new EachToForPredicate();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        GrMethodCallExpression expression = (GrMethodCallExpression) element;
        GrClosableBlock block = expression.getClosureArguments()[0];
        GrParameterList parameterList = block.getParameterList();
        GrParameter[] parameters = parameterList.getParameters();

        String var;
        if (parameters.length == 1) {
            var = parameters[0].getText();
            var = StringUtil.replace(var, GrModifier.DEF, "");
        }
        else {
            var = "it";
        }

        GrExpression invokedExpression = expression.getInvokedExpression();
        GrExpression qualifier = ((GrReferenceExpression) invokedExpression).getQualifierExpression();
        GroovyPsiElementFactory elementFactory = GroovyPsiElementFactory.getInstance(element.getProject());
        if (qualifier == null) {
            qualifier = elementFactory.createExpressionFromText("this");
        }

        StringBuilder builder = new StringBuilder();
        builder.append("for (").append(var).append(" in ").append(qualifier.getText()).append(") {\n");
        String text = block.getText();
        PsiElement blockArrow = block.getArrow();
        int index;
        if (blockArrow != null) {
            index = blockArrow.getStartOffsetInParent() + blockArrow.getTextLength();
        }
        else {
            index = 1;
        }
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) index++;
        text = text.substring(index, text.length() - 1);
        builder.append(text);
        builder.append("}");

        GrStatement statement = elementFactory.createStatementFromText(builder.toString());
        GrForStatement forStatement = (GrForStatement) expression.replaceWithStatement(statement);
        GrForClause clause = forStatement.getClause();
        GrVariable variable = clause.getDeclaredVariable();

        if (variable == null) {
            return;
        }

        if (ApplicationManager.getApplication().isUnitTestMode() || IntentionPreviewUtils.isIntentionPreviewActive()) {
            return;
        }

        PsiDocumentManager documentManager = PsiDocumentManager.getInstance(project);
        Document doc = documentManager.getDocument(element.getContainingFile());
        if (doc == null) {
            return;
        }

        documentManager.doPostponedOperationsAndUnblockDocument(doc);
        editor.getCaretModel().moveToOffset(variable.getTextOffset());
        new VariableInplaceRenamer(variable, editor).performInplaceRename();
    }

    private static class EachToForPredicate implements PsiElementPredicate {
        @Override
        @RequiredReadAction
        public boolean satisfiedBy(PsiElement element) {
            if (element instanceof GrMethodCallExpression) {
                GrMethodCallExpression expression = (GrMethodCallExpression) element;
//                final PsiElement parent = expression.getParent();
//                if (parent instanceof GrAssignmentExpression) return false;
//                if (parent instanceof GrArgumentList) return false;
//                if (parent instanceof GrReturnStatement) return false;
//                if (!(parent instanceof GrCodeBlock || parent instanceof GrIfStatement|| parent instanceof GrCaseSection)) return false;

                if (expression.getInvokedExpression() instanceof GrReferenceExpression invokedRefExpr) {
                    if ("each".equals(invokedRefExpr.getReferenceName())) {
                        GrArgumentList argumentList = expression.getArgumentList();
                        if (argumentList != null) {
                            if (PsiImplUtil.hasExpressionArguments(argumentList)) {
                                return false;
                            }
                            if (PsiImplUtil.hasNamedArguments(argumentList)) {
                                return false;
                            }
                        }
                        GrClosableBlock[] closureArguments = expression.getClosureArguments();
                        if (closureArguments.length != 1) {
                            return false;
                        }
                        GrParameter[] parameters = closureArguments[0].getParameterList().getParameters();
                        return parameters.length <= 1;
                    }
                }
            }
            return false;
        }
    }
}
