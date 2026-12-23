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
package org.jetbrains.plugins.groovy.impl.refactoring.extract.closure;

import com.intellij.java.impl.refactoring.IntroduceParameterRefactoring;
import com.intellij.java.impl.refactoring.introduceParameter.ExternalUsageInfo;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.language.psi.SmartPsiElementPointer;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.localize.LocalizeValue;
import consulo.usage.UsageInfo;
import consulo.util.collection.MultiMap;
import consulo.util.lang.ref.SimpleReference;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyRefactoringUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.ExtractUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.parameter.GrIntroduceClosureParameterProcessor;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.parameter.GrIntroduceParameterSettings;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.parameter.GroovyIntroduceParameterUtil;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrCall;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.util.GrStatementOwner;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Max Medvedev
 */
public class ExtractClosureFromClosureProcessor extends ExtractClosureProcessorBase {
    public ExtractClosureFromClosureProcessor(@Nonnull GrIntroduceParameterSettings helper) {
        super(helper);
    }

    @Override
    @RequiredReadAction
    protected void collectConflicts(SimpleReference<UsageInfo[]> refUsages, MultiMap<PsiElement, LocalizeValue> conflicts) {
        UsageInfo[] usagesIn = refUsages.get();
        if (!myHelper.generateDelegate()) {
            for (GrStatement statement : myHelper.getStatements()) {
                GroovyIntroduceParameterUtil.detectAccessibilityConflicts(
                    statement,
                    usagesIn,
                    conflicts,
                    myHelper.replaceFieldsWithGetters() != IntroduceParameterRefactoring.REPLACE_FIELDS_WITH_GETTERS_NONE,
                    myProject
                );
            }
        }
    }

    @Override
    @RequiredWriteAction
    protected void performRefactoring(@Nonnull UsageInfo[] usages) {
        GrIntroduceClosureParameterProcessor.processExternalUsages(usages, myHelper, generateClosure(myHelper));
        SmartPsiElementPointer<GrExpression> stringPart = GrIntroduceClosureParameterProcessor.processClosure(usages, myHelper);
        if (stringPart != null) {
            runAfterRefactoring(() -> GroovyIntroduceParameterUtil.moveCaretAfter(stringPart));
        }

        GrStatementOwner declarationOwner = GroovyRefactoringUtil.getDeclarationOwner(myHelper.getStatements()[0]);
        ExtractUtil.replaceStatement(declarationOwner, myHelper);
    }

    @Nonnull
    @Override
    @RequiredReadAction
    protected UsageInfo[] findUsages() {
        GrVariable var = (GrVariable) myHelper.getToSearchFor();
        if (var != null) {
            List<UsageInfo> result = new ArrayList<>();
            for (PsiReference ref : ReferencesSearch.search(var, GlobalSearchScope.allScope(myHelper.getProject()), true)) {
                PsiElement element = ref.getElement();
                if (element.getLanguage() != GroovyLanguage.INSTANCE) {
                    result.add(new OtherLanguageUsageInfo(ref));
                    continue;
                }

                GrCall call = GroovyRefactoringUtil.getCallExpressionByMethodReference(element);
                if (call == null) {
                    continue;
                }

                result.add(new ExternalUsageInfo(element));
            }
            return result.toArray(new UsageInfo[result.size()]);
        }
        return UsageInfo.EMPTY_ARRAY;
    }
}
