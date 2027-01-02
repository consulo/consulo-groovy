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
package org.jetbrains.plugins.groovy.impl.intentions.conversions;

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.util.io.FileUtil;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.actions.GroovyTemplates;
import org.jetbrains.plugins.groovy.impl.actions.GroovyTemplatesFactory;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.IntentionUtils;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.groovydoc.psi.api.GrDocComment;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFile;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrTypeDefinition;

import java.util.List;

/**
 * @author Maxim.Medvedev
 */
public class MoveClassToNewFileIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.MoveClassToNewFileIntention";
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
        return GroovyIntentionLocalize.intentionMoveClassToNewFileDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionMoveClassToNewFileBefore(),
            GroovyIntentionLocalize.intentionMoveClassToNewFileAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.moveClassToNewFileIntentionName();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        GrTypeDefinition psiClass = (GrTypeDefinition) element.getParent();
        String name = psiClass.getName();

        PsiFile file = psiClass.getContainingFile();
        String fileExtension = FileUtil.getExtension(file.getName());
        String newFileName = name + "." + fileExtension;
        PsiDirectory dir = file.getParent();
        if (dir != null) {
            if (dir.findFile(newFileName) != null) {
                if (!Application.get().isUnitTestMode()) {
                    LocalizeValue message = GroovyIntentionLocalize.fileExists(newFileName, dir.getName());
                    CommonRefactoringUtil.showErrorHint(project, editor, message, getName(), null);
                }
                return;
            }
        }

        GroovyFile newFile =
            (GroovyFile) GroovyTemplatesFactory.createFromTemplate(dir, name, newFileName, GroovyTemplates.GROOVY_CLASS, true);
        GrTypeDefinition template = newFile.getTypeDefinitions()[0];
        PsiElement newClass = template.replace(psiClass);
        GrDocComment docComment = psiClass.getDocComment();
        if (newClass instanceof GrTypeDefinition && docComment != null) {
            GrDocComment newDoc = ((GrTypeDefinition) newClass).getDocComment();
            if (newDoc != null) {
                newDoc.replace(docComment);
            }
            else {
                PsiElement parent = newClass.getParent();
                parent.addBefore(docComment, psiClass);
                parent.getNode().addLeaf(GroovyTokenTypes.mNLS, "\n", psiClass.getNode());
            }
            docComment.delete();
        }
        psiClass.delete();
        IntentionUtils.positionCursor(project, newClass.getContainingFile(), newClass.getNavigationElement());
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new ClassNameDiffersFromFileNamePredicate(null, true);
    }

    @Nonnull
    @Override
    @RequiredReadAction
    protected IntentionPreviewInfo generatePreview(IntentionContext previewContext) {
        return IntentionPreviewInfo.EMPTY;
    }
}
