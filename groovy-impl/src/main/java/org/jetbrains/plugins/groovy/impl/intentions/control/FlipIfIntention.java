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
package org.jetbrains.plugins.groovy.impl.intentions.control;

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
import org.codehaus.groovy.runtime.DefaultGroovyMethods;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrIfStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;

import java.util.List;

/**
 * @author Max Medvedev
 */
public class FlipIfIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.FlipIfIntention";
    }

    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{GroovyIntentionLocalize.intentionGroupControlFlow()};
    }

    @Override
    public LocalizeValue getDescription() {
        return GroovyIntentionLocalize.intentionFlipIfDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionFlipIfBefore(),
            GroovyIntentionLocalize.intentionFlipIfAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.flipIfIntentionName();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        GrIfStatement ifStatement = DefaultGroovyMethods.asType(element.getParent(), GrIfStatement.class);
        GrIfStatement elseIf = getElseIf(ifStatement);

        GrIfStatement elseIfCopy = DefaultGroovyMethods.asType(elseIf.copy(), GrIfStatement.class);

        elseIf.getCondition().replaceWithExpression(ifStatement.getCondition(), true);
        elseIf.getThenBranch().replaceWithStatement(ifStatement.getThenBranch());

        ifStatement.getCondition().replaceWithExpression(elseIfCopy.getCondition(), true);
        ifStatement.getThenBranch().replaceWithStatement(elseIfCopy.getThenBranch());
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> {
            if (!element.getNode().getElementType().equals(GroovyTokenTypes.kIF)) {
                return false;
            }
            if (!(element.getParent() instanceof GrIfStatement)) {
                return false;
            }

            GrIfStatement ifStatement = DefaultGroovyMethods.asType(element.getParent(), GrIfStatement.class);

            GrIfStatement elseIf = getElseIf(ifStatement);
            return elseIf != null && checkIf(ifStatement) && checkIf(elseIf);
        };
    }

    private static GrIfStatement getElseIf(GrIfStatement ifStatement) {
        GrStatement elseBranch = ifStatement.getElseBranch();
        if (elseBranch == null) {
            return null;
        }

        if (elseBranch instanceof GrIfStatement) {
            return DefaultGroovyMethods.asType(elseBranch, GrIfStatement.class);
        }
        else {
            return null;
        }
    }

    private static boolean checkIf(GrIfStatement ifStatement) {
        return ifStatement.getCondition() != null && ifStatement.getThenBranch() != null;
    }
}
