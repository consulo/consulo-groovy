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

import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiModifier;
import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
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
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariableDeclaration;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrOpenBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.branch.GrReturnStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.util.GroovyPropertyUtils;

import java.util.List;

/**
 * @author Max Medvedev
 */
public class ConvertSimpleGetterToPropertyIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.ConvertSimpleGetterToPropertyIntention";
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
        return GroovyIntentionLocalize.intentionConvertSimpleGetterToPropertyDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionConvertSimpleGetterToPropertyBefore(),
            GroovyIntentionLocalize.intentionConvertSimpleGetterToPropertyAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.convertSimpleGetterToPropertyIntentionName();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        GrMethod method = (GrMethod) element.getParent();

        GrStatement statement = method.getBlock().getStatements()[0];

        GrExpression value;
        if (statement instanceof GrReturnStatement) {
            value = ((GrReturnStatement) statement).getReturnValue();
        }
        else {
            value = (GrExpression) statement;
        }

        String fieldName = GroovyPropertyUtils.getPropertyNameByGetter(method);

        String[] modifiers;
        if (method.isStatic()) {
            modifiers = new String[]{PsiModifier.STATIC, PsiModifier.FINAL,};
        }
        else {
            modifiers = new String[]{PsiModifier.FINAL};
        }
        GrVariableDeclaration declaration = GroovyPsiElementFactory.getInstance(project)
            .createFieldDeclaration(modifiers, fieldName, value, method.getReturnType());

        PsiClass aClass = method.getContainingClass();
        PsiElement replaced = aClass.addBefore(declaration, method);
        JavaCodeStyleManager.getInstance(project).shortenClassReferences(replaced);

        method.delete();
    }


    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> {
            PsiElement parent = element.getParent();
            if (!(parent instanceof GrMethod method) || method.getNameIdentifierGroovy() != element) {
                return false;
            }

            GrOpenBlock block = method.getBlock();
            if (block == null) {
                return false;
            }

            GrStatement[] statements = block.getStatements();
            if (statements.length != 1) {
                return false;
            }

            if (!GroovyPropertyUtils.isSimplePropertyGetter(method)) {
                return false;
            }
            if (GroovyPropertyUtils.findFieldForAccessor(method, true) != null) {
                return false;
            }


            GrStatement statement = statements[0];
            if (!(statement instanceof GrReturnStatement returnStmt && returnStmt.getReturnValue() != null
                || statement instanceof GrExpression expression && expression.getType() != PsiType.VOID)) {
                return false;
            }
            return true;
        };
    }
}
