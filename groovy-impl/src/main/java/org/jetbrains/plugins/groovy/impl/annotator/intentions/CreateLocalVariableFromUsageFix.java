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
package org.jetbrains.plugins.groovy.impl.annotator.intentions;

import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.impl.intentions.base.IntentionUtils;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiClassType;
import com.intellij.java.language.psi.PsiType;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.document.util.TextRange;
import consulo.fileEditor.FileEditorManager;
import consulo.groovy.localize.GroovyLocalize;
import consulo.ide.impl.idea.codeInsight.CodeInsightUtilBase;
import consulo.language.editor.intention.SyntheticIntentionAction;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.template.Template;
import consulo.language.editor.template.TemplateBuilder;
import consulo.language.editor.template.TemplateBuilderFactory;
import consulo.language.editor.template.TemplateManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.collection.ArrayUtil;
import consulo.virtualFileSystem.VirtualFile;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.impl.template.expressions.ChooseTypeExpression;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariableDeclaration;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrTypeElement;
import org.jetbrains.plugins.groovy.lang.psi.api.util.GrVariableDeclarationOwner;
import org.jetbrains.plugins.groovy.lang.psi.expectedTypes.GroovyExpectedTypesProvider;
import org.jetbrains.plugins.groovy.lang.psi.expectedTypes.TypeConstraint;

/**
 * @author ven
 */
public class CreateLocalVariableFromUsageFix implements SyntheticIntentionAction {
    private final GrVariableDeclarationOwner myOwner;
    private final GrReferenceExpression myRefExpression;

    public CreateLocalVariableFromUsageFix(GrReferenceExpression refExpression, GrVariableDeclarationOwner owner) {
        myRefExpression = refExpression;
        myOwner = owner;
    }

    @Nonnull
    @Override
    public LocalizeValue getText() {
        return GroovyLocalize.createVariableFromUsage(myRefExpression.getReferenceName());
    }

    @Override
    public boolean isAvailable(@Nonnull Project project, Editor editor, PsiFile file) {
        return myOwner.isValid() && myRefExpression.isValid();
    }

    @Override
    @RequiredUIAccess
    public void invoke(@Nonnull Project project, Editor editor, PsiFile file) throws IncorrectOperationException {
        PsiClassType type = JavaPsiFacade.getInstance(project).getElementFactory()
            .createTypeByFQClassName("Object", GlobalSearchScope.allScope(project));
        GrVariableDeclaration decl = GroovyPsiElementFactory.getInstance(project).createVariableDeclaration(
            ArrayUtil.EMPTY_STRING_ARRAY,
            "",
            type,
            myRefExpression.getReferenceName()
        );
        int offset = myRefExpression.getTextRange().getStartOffset();
        GrStatement anchor = findAnchor(file, offset);

        TypeConstraint[] constraints = GroovyExpectedTypesProvider.calculateTypeConstraints(myRefExpression);
        if (myRefExpression.equals(anchor)) {
            decl = myRefExpression.replaceWithStatement(decl);
        }
        else {
            decl = myOwner.addVariableDeclarationBefore(decl, anchor);
        }
        GrTypeElement typeElement = decl.getTypeElementGroovy();
        assert typeElement != null;
        ChooseTypeExpression expr = new ChooseTypeExpression(constraints, PsiManager.getInstance(project), typeElement.getResolveScope());
        TemplateBuilder builder = TemplateBuilderFactory.getInstance().createTemplateBuilder(decl);
        builder.replaceElement(typeElement, expr);
        decl = CodeInsightUtilBase.forcePsiPostprocessAndRestoreElement(decl);
        Template template = builder.buildTemplate();

        GrVariableDeclaration createdDecl = decl;
        // the editor is not available at once, the template is started in own command when the file is opened
        IntentionUtils.positionCursor(project, myOwner.getContainingFile(), createdDecl, newEditor -> {
            TextRange range = createdDecl.getTextRange();
            newEditor.getDocument().deleteString(range.getStartOffset(), range.getEndOffset());

            TemplateManager manager = TemplateManager.getInstance(project);
            manager.startTemplate(newEditor, template);
        });
    }

    @Nullable
    @RequiredReadAction
    private GrStatement findAnchor(PsiFile file, int offset) {
        PsiElement element = file.findElementAt(offset);
        if (element == null && offset > 0) {
            element = file.findElementAt(offset - 1);
        }
        while (element != null) {
            if (myOwner.equals(element.getParent())) {
                return element instanceof GrStatement statement ? statement : null;
            }
            element = element.getParent();
        }
        return null;
    }

    @Override
    public boolean startInWriteAction() {
        return true;
    }

    @Nonnull
    @Override
    @RequiredReadAction
    public IntentionPreviewInfo generatePreview(@Nonnull Project project, @Nonnull Editor editor, @Nonnull PsiFile psiFile) {
        TypeConstraint[] constraints = GroovyExpectedTypesProvider.calculateTypeConstraints(myRefExpression);
        PsiType type = constraints.length == 0 || PsiType.VOID.equals(constraints[0].getType())
            ? PsiType.getJavaLangObject(myRefExpression.getManager(), myRefExpression.getResolveScope())
            : constraints[0].getType();
        GrVariableDeclaration declaration = GroovyPsiElementFactory.getInstance(project).createVariableDeclaration(
            ArrayUtil.EMPTY_STRING_ARRAY,
            "",
            type,
            myRefExpression.getReferenceName()
        );
        return new IntentionPreviewInfo.CustomDiff(GroovyFileType.GROOVY_FILE_TYPE, "", declaration.getText());
    }
}
