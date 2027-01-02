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
package org.jetbrains.plugins.groovy.impl.intentions.conversions;

import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyRefactoringUtil;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.auxiliary.GrListOrMap;
import org.jetbrains.plugins.groovy.lang.psi.api.auxiliary.modifiers.GrModifier;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariableDeclaration;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrTypeElement;

import java.util.List;

/**
 * @author Max Medvedev
 */
public class GrSplitDeclarationIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.GrSplitDeclarationIntention";
    }

    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{GroovyIntentionLocalize.intentionGroupConversions()};
    }

    @Override
    public LocalizeValue getDescription() {
        return GroovyIntentionLocalize.intentionGrSplitDeclarationDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionGrSplitDeclarationBefore(),
            GroovyIntentionLocalize.intentionGrSplitDeclarationAfter()
        ));
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        if (!(element instanceof GrVariableDeclaration declaration)) {
            return;
        }

        GrVariable[] variables = declaration.getVariables();
        if (variables.length == 1) {
            processSingleVar(project, declaration, variables[0]);
        }
        else if (variables.length > 1) {
            if (!declaration.isTuple() || declaration.getTupleInitializer() instanceof GrListOrMap) {
                processMultipleVars(project, declaration);
            }
            else {
                processTuple(project, declaration);
            }
        }
    }

    @RequiredWriteAction
    private static void processTuple(Project project, GrVariableDeclaration declaration) {
        GrExpression initializer = declaration.getTupleInitializer();
        assert initializer != null;

        GroovyPsiElementFactory factory = GroovyPsiElementFactory.getInstance(project);

        GrVariable[] variables = declaration.getVariables();

        StringBuilder assignmentBuilder = new StringBuilder();
        assignmentBuilder.append('(');
        for (GrVariable variable : variables) {
            assignmentBuilder.append(variable.getName()).append(',');
        }
        assignmentBuilder.replace(assignmentBuilder.length() - 1, assignmentBuilder.length(), ")=");
        assignmentBuilder.append(initializer.getText());

        GrStatement assignment = factory.createStatementFromText(assignmentBuilder.toString());

        declaration = GroovyRefactoringUtil.addBlockIntoParent(declaration);
        declaration.getParent().addAfter(assignment, declaration);

        initializer.delete();
    }

    @RequiredWriteAction
    private static void processMultipleVars(Project project, GrVariableDeclaration declaration) {
        GrVariable[] variables = declaration.getVariables();
        String modifiers = declaration.getModifierList().getText();
        GrStatement[] sts = new GrStatement[variables.length];
        for (int i = 0; i < variables.length; i++) {
            sts[i] = createVarDeclaration(project, variables[i], modifiers, declaration.isTuple());
        }

        declaration = GroovyRefactoringUtil.addBlockIntoParent(declaration);

        for (int i = sts.length - 1; i >= 0; i--) {
            declaration.getParent().addAfter(sts[i], declaration);
        }

        declaration.delete();
    }

    @RequiredWriteAction
    private static void processSingleVar(Project project, GrVariableDeclaration declaration, GrVariable variable) {
        GrExpression initializer = variable.getInitializerGroovy();
        if (initializer != null) {
            GroovyPsiElementFactory factory = GroovyPsiElementFactory.getInstance(project);
            GrExpression assignment = factory.createExpressionFromText(variable.getName() + " = " + initializer.getText());
            initializer.delete();
            declaration = GroovyRefactoringUtil.addBlockIntoParent(declaration);
            declaration.getParent().addAfter(assignment, declaration);
        }
    }

    @RequiredWriteAction
    private static GrStatement createVarDeclaration(Project project, GrVariable variable, String modifiers, boolean isTuple) {
        StringBuilder builder = new StringBuilder();
        builder.append(modifiers).append(' ');
        GrTypeElement typeElement = variable.getTypeElementGroovy();
        if (typeElement != null) {
            builder.append(typeElement.getText()).append(' ');
        }
        builder.append(variable.getName());
        GrExpression initializer = variable.getInitializerGroovy();
        if (initializer != null) {
            builder.append('=').append(initializer.getText());
        }
        GroovyPsiElementFactory factory = GroovyPsiElementFactory.getInstance(project);
        GrVariableDeclaration decl = (GrVariableDeclaration) factory.createStatementFromText(builder);
        if (isTuple && (variable.getDeclaredType() != null || decl.getModifierList().getModifiers().length > 1)) {
            decl.getModifierList().setModifierProperty(GrModifier.DEF, false);
        }
        return decl;
    }

    private LocalizeValue myText = LocalizeValue.empty();

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return myText;
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> {
            if (element instanceof GrVariableDeclaration decl) {
                GrVariable[] variables = decl.getVariables();
                if (variables.length > 1 && GroovyRefactoringUtil.isLocalVariable(variables[0])) {
                    if (!decl.isTuple() || decl.getTupleInitializer() instanceof GrListOrMap) {
                        myText = GroovyIntentionLocalize.splitIntoSeparateDeclaration();
                    }
                    else {
                        myText = GroovyIntentionLocalize.splitIntoDeclarationAndAssignment();
                    }
                    return true;
                }
                else if (variables.length == 1
                    && GroovyRefactoringUtil.isLocalVariable(variables[0])
                    && variables[0].getInitializerGroovy() != null) {
                    myText = GroovyIntentionLocalize.splitIntoDeclarationAndAssignment();
                    return true;
                }
            }
            return false;
        };
    }
}
