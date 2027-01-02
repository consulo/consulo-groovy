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
package org.jetbrains.plugins.groovy.impl.intentions.conversions;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.refactoring.RefactoringFactory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.io.FileUtil;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrTypeDefinition;

import java.util.List;
import java.util.function.Consumer;

/**
 * @author Maxim.Medvedev
 */
public class RenameFileWithClassIntention extends Intention implements Consumer<GrTypeDefinition> {
    private String myNewFileName = null;

    @Override
    public String getId() {
        return "groovy.RenameFileWithClassIntention";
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
        return GroovyIntentionLocalize.intentionRenameFileWithClassDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionRenameFileWithClassBefore(),
            GroovyIntentionLocalize.intentionRenameFileWithClassAfter()
        ));
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        PsiFile file = element.getContainingFile();
        RefactoringFactory.getInstance(project).createRename(file, myNewFileName, true, true).run();
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.renameFileTo0(myNewFileName);
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new ClassNameDiffersFromFileNamePredicate(this);
    }

    @Override
    @RequiredReadAction
    public void accept(GrTypeDefinition def) {
        String name = def.getName();
        PsiFile file = def.getContainingFile();
        myNewFileName = name + "." + FileUtil.getExtension(file.getName());
    }

    @Nonnull
    @Override
    @RequiredReadAction
    protected IntentionPreviewInfo generatePreview(IntentionContext previewContext) {
        return IntentionPreviewInfo.EMPTY;
    }
}
