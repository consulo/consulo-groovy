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
package org.jetbrains.plugins.groovy.impl.dsl;

import consulo.execution.unscramble.UnscrambleService;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.annotation.Nonnull;

public class InvestigateFix implements LocalQuickFix {
    private final String myReason;

    public InvestigateFix(String reason) {
        myReason = reason;
    }

    @RequiredUIAccess
    static void analyzeStackTrace(Project project, String exceptionText) {
        UnscrambleService unscrambleService = project.getInstance(UnscrambleService.class);
        unscrambleService.showAsync(exceptionText);
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return LocalizeValue.localizeTODO("View details");
    }

    @Override
    public boolean isAvailable(ProblemDescriptor descriptor) {
        return true;
    }

    @Override
    public void applyFix(Project project, ProblemDescriptor descriptor) {
        analyzeStackTrace(project, myReason);
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }
}
