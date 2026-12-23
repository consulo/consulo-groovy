/*
 * Copyright 2000-2010 JetBrains s.r.o.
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
package org.jetbrains.plugins.groovy.impl.refactoring.changeSignature;

import com.intellij.java.impl.refactoring.changeSignature.ChangeSignatureViewDescriptor;
import com.intellij.java.language.psi.PsiMethod;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.refactoring.changeSignature.ChangeSignatureProcessorBase;
import consulo.language.editor.refactoring.rename.RenameUtil;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.UsageInfo;
import consulo.usage.UsageViewDescriptor;
import consulo.util.collection.MultiMap;
import consulo.util.lang.ref.SimpleReference;
import jakarta.annotation.Nonnull;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * @author Maxim.Medvedev
 */
public class GrChangeSignatureProcessor extends ChangeSignatureProcessorBase {
    public static final Logger LOG = Logger.getInstance(GrChangeSignatureProcessor.class);

    public GrChangeSignatureProcessor(@Nonnull Project project, GrChangeInfoImpl changeInfo) {
        super(project, changeInfo);
    }

    @Override
    public GrChangeInfoImpl getChangeInfo() {
        return (GrChangeInfoImpl)super.getChangeInfo();
    }

    @Nonnull
    @Override
    protected UsageViewDescriptor createUsageViewDescriptor(@Nonnull UsageInfo[] usages) {
        return new ChangeSignatureViewDescriptor(getChangeInfo().getMethod());
    }

    @Override
    protected void refreshElements(PsiElement[] elements) {
        boolean condition = elements.length == 1 && elements[0] instanceof PsiMethod;
        LOG.assertTrue(condition);
        getChangeInfo().updateMethod((PsiMethod)elements[0]);
    }

    @Override
    @RequiredReadAction
    protected void collectConflicts(SimpleReference<UsageInfo[]> refUsages, MultiMap<PsiElement, LocalizeValue> conflicts) {
        super.collectConflicts(refUsages, conflicts);

        UsageInfo[] usagesIn = refUsages.get();
        RenameUtil.addConflictDescriptions(usagesIn, conflicts);
        Set<UsageInfo> usagesSet = new LinkedHashSet<>(Arrays.asList(usagesIn));
        RenameUtil.removeConflictUsages(usagesSet);
        refUsages.set(usagesSet.toArray(UsageInfo.EMPTY_ARRAY));
    }

    /**
     * Asks about the conflicts also when the change is started without a dialog, e.g. by a quick fix.
     */
    @Override
    @RequiredUIAccess
    protected CompletableFuture<Boolean> preprocessUsagesAsync(
        SimpleReference<UsageInfo[]> refUsages,
        MultiMap<PsiElement, LocalizeValue> conflicts
    ) {
        if (!conflicts.isEmpty() && myPrepareSuccessfulSwingThreadCallback == null) {
            setPrepareSuccessfulSwingThreadCallback(() -> {
            });
        }
        return super.preprocessUsagesAsync(refUsages, conflicts);
    }
}
