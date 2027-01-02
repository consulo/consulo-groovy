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
package org.jetbrains.plugins.groovy.impl.annotator.intentions;

import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFile;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrForStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.clauses.GrForClause;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.clauses.GrForInClause;

/**
 * @author Max Medvedev
 */
public class ReplaceDelimiterFix implements LocalQuickFix {
    @Nonnull
    @Override
    public LocalizeValue getName() {
        return LocalizeValue.localizeTODO("Replace ':' with 'in'");
    }

    @Override
    public boolean isAvailable(ProblemDescriptor descriptor) {
        return true;
    }

    @Override
    @RequiredUIAccess
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        PsiElement at = descriptor.getFile().findElementAt(descriptor.getOffset());
        GrForStatement forStatement = PsiTreeUtil.getParentOfType(at, GrForStatement.class);
        if (forStatement == null) {
            return;
        }
        GrForClause clause = forStatement.getClause();
        if (clause instanceof GrForInClause forInClause) {
            GroovyFile f = GroovyPsiElementFactory.getInstance(project).createGroovyFile("in", false, null);
            PsiElement child = f.getFirstChild().getFirstChild();
            PsiElement delimiter = forInClause.getDelimiter();
            delimiter.replace(child);
        }
    }

    @Override
    public boolean startInWriteAction() {
        return true;
    }
}
