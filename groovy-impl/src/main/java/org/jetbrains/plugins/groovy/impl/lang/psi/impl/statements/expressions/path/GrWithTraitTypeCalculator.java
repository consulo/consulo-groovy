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
package org.jetbrains.plugins.groovy.impl.lang.psi.impl.statements.expressions.path;

import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.PsiTypesUtil;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrMethodCall;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrGdkMethod;
import org.jetbrains.plugins.groovy.lang.psi.impl.GrTraitType;
import org.jetbrains.plugins.groovy.lang.psi.typeEnhancers.GrCallExpressionTypeCalculator;
import org.jetbrains.plugins.groovy.lang.psi.util.GrTraitUtil;
import org.jetbrains.plugins.groovy.lang.psi.util.GroovyCommonClassNames;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Max Medvedev
 * @since 2014-05-21
 */
public class GrWithTraitTypeCalculator extends GrCallExpressionTypeCalculator {
    @Override
    @RequiredReadAction
    protected @Nullable PsiType calculateReturnType(@Nonnull GrMethodCall callExpression, @Nonnull PsiMethod resolvedMethod) {
        if (!"withTraits".equals(resolvedMethod.getName())) {
            return null;
        }

        if (resolvedMethod instanceof GrGdkMethod gdkMethod) {
            resolvedMethod = gdkMethod.getStaticMethod();
        }

        if (!(callExpression.getInvokedExpression() instanceof GrReferenceExpression invokedRefExpr)) {
            return null;
        }
        GrExpression originalObject = invokedRefExpr.getQualifierExpression();
        if (originalObject == null) {
            return null;
        }

        if (!(originalObject.getType() instanceof PsiClassType invokedClassType)) {
            return null;
        }

        PsiClass containingClass = resolvedMethod.getContainingClass();
        if (containingClass == null || !GroovyCommonClassNames.DEFAULT_GROOVY_METHODS.equals(containingClass.getQualifiedName())) {
            return null;
        }

        List<PsiClassType> traits = new ArrayList<>();
        GrExpression[] args = callExpression.getArgumentList().getExpressionArguments();
        for (GrExpression arg : args) {
            PsiType type = arg.getType();
            PsiType classItem = PsiUtil.substituteTypeParameter(type, CommonClassNames.JAVA_LANG_CLASS, 0, false);
            PsiClass psiClass = PsiTypesUtil.getPsiClass(classItem);
            if (GrTraitUtil.isTrait(psiClass)) {
                traits.add((PsiClassType) classItem);
            }
        }

        return GrTraitType.createTraitClassType(callExpression, invokedClassType, traits, callExpression.getResolveScope());
    }
}
