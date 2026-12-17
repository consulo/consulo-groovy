/*
 * Copyright 2000-2009 JetBrains s.r.o.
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
package org.jetbrains.plugins.groovy.lang.resolve;

import com.intellij.java.language.psi.PsiType;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.psi.PsiManager;
import org.jetbrains.plugins.groovy.codeInspection.utils.ControlFlowUtils;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.branch.GrReturnStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.util.GrStatementOwner;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.TypesUtil;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * @author ven
 */
public class MethodTypeInferencer implements Supplier<PsiType> {
    private final GrStatementOwner myBlock;

    public MethodTypeInferencer(GrStatementOwner block) {
        myBlock = block;
    }

    @Override
    @RequiredReadAction
    public @Nullable PsiType get() {
        List<GrStatement> returns = ControlFlowUtils.collectReturns(myBlock);
        if (returns.isEmpty()) {
            return PsiType.VOID;
        }

        PsiType result = null;
        PsiManager manager = myBlock.getManager();
        for (GrStatement returnStatement : returns) {
            GrExpression value = switch (returnStatement) {
                case GrReturnStatement rs -> rs.getReturnValue();
                case GrExpression e -> e;
                default -> null;
            };

            if (value != null) {
                result = TypesUtil.getLeastUpperBoundNullable(result, value.getType(), manager);
            }
        }

        return result;
    }
}
