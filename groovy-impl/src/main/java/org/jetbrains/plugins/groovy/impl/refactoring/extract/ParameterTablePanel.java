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

package org.jetbrains.plugins.groovy.impl.refactoring.extract;

import com.intellij.java.language.psi.PsiPrimitiveType;
import com.intellij.java.language.psi.PsiType;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.UnifiedAbstractParameterTablePanel;
import consulo.localize.LocalizeValue;
import consulo.ui.Table;
import consulo.ui.annotation.RequiredUIAccess;
import org.jetbrains.plugins.groovy.lang.psi.impl.GroovyNamesUtil;

/**
 * The parameters of the Groovy extract refactorings: whether to pass a variable, its type and its name. Reordering and edits go
 * to the parameter infos of the helper.
 *
 * @author ilyas
 */
public abstract class ParameterTablePanel extends UnifiedAbstractParameterTablePanel<ParameterInfo> {
    private final ParameterInfo[] myParameterInfos;

    public ParameterTablePanel(ExtractInfoHelper helper) {
        super(helper.getParameterInfos());
        myParameterInfos = helper.getParameterInfos();
    }

    @Override
    @RequiredUIAccess
    protected void addColumns(Table<ParameterInfo> table) {
        addPassParameterColumn(table);
        table.addColumn(RefactoringLocalize.columnNameType(), ParameterTablePanel::getPresentableType)
            .setRenderer((presentation, item) -> presentation.append(LocalizeValue.of(item.getValue())));
        addNameColumn(table);
    }

    private static String getPresentableType(ParameterInfo info) {
        PsiType type = info.getType();
        PsiPrimitiveType unboxed = PsiPrimitiveType.getUnboxedType(type);
        PsiType presentable = unboxed != null ? unboxed : type;
        return presentable != null ? presentable.getPresentableText() : "";
    }

    @Override
    protected boolean isValidName(String name) {
        return GroovyNamesUtil.isIdentifier(name);
    }

    @Override
    @RequiredUIAccess
    protected final void updateSignature() {
        ParameterInfo[] order = getVariableData();
        for (int i = 0; i < order.length; i++) {
            myParameterInfos[i] = order[i];
            myParameterInfos[i].setPosition(i);
        }
        parametersChanged();
    }

    /**
     * Called after a parameter was edited or moved.
     */
    @RequiredUIAccess
    protected abstract void parametersChanged();
}
