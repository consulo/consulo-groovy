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
package org.jetbrains.plugins.groovy.impl.annotator.intentions;

import com.intellij.java.impl.codeInsight.daemon.impl.quickfix.CreateFieldFromUsageHelper;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.util.PsiUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.template.Template;
import consulo.language.editor.template.TemplateManager;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.impl.intentions.base.IntentionUtils;
import org.jetbrains.plugins.groovy.lang.psi.api.auxiliary.modifiers.GrModifier;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariableDeclaration;
import org.jetbrains.plugins.groovy.lang.psi.expectedTypes.TypeConstraint;
import org.jetbrains.plugins.groovy.lang.psi.impl.synthetic.GroovyScriptClass;
import org.jetbrains.plugins.groovy.lang.psi.util.GroovyCommonClassNames;

/**
 * @author Maxim.Medvedev
 */
public class CreateFieldFix {
    private final PsiClass myTargetClass;

    protected PsiClass getTargetClass() {
        return myTargetClass;
    }

    protected CreateFieldFix(PsiClass targetClass) {
        myTargetClass = targetClass;
    }

    public boolean isAvailable() {
        return myTargetClass.isValid();
    }

    @RequiredUIAccess
    protected void doFix(
        @Nonnull Project project,
        @Nonnull @GrModifier.ModifierConstant String[] modifiers,
        @Nonnull String fieldName,
        @Nonnull TypeConstraint[] typeConstraints,
        @Nonnull PsiElement context
    ) throws IncorrectOperationException {
        PsiField field = createField(project, modifiers, fieldName);
        if (field == null) {
            return;
        }

        field = CreateFieldFromUsageHelper.insertField(myTargetClass, field, context);
        JavaCodeStyleManager.getInstance(project).shortenClassReferences(field.getParent());

        PsiField createdField = field;
        // the editor is not available at once, the template is started in own command when the file is opened
        IntentionUtils.positionCursor(project, myTargetClass.getContainingFile(), createdField, newEditor -> {
            Template template =
                CreateFieldFromUsageHelper.setupTemplate(createdField, typeConstraints, myTargetClass, newEditor, context, false);
            TemplateManager manager = TemplateManager.getInstance(project);
            manager.startTemplate(newEditor, template);
        });
    }

    @Nonnull
    @RequiredReadAction
    IntentionPreviewInfo generatePreview(
        @Nonnull Project project,
        @Nonnull @GrModifier.ModifierConstant String[] modifiers,
        @Nonnull String fieldName
    ) {
        PsiField field = createField(project, modifiers, fieldName);
        if (field == null) {
            return IntentionPreviewInfo.EMPTY;
        }
        PsiElement declaration = field.getParent() instanceof GrVariableDeclaration varDeclaration ? varDeclaration : field;
        return new IntentionPreviewInfo.CustomDiff(
            GroovyFileType.GROOVY_FILE_TYPE,
            myTargetClass.getName(),
            "",
            declaration.getText()
        );
    }

    @Nullable
    private PsiField createField(
        @Nonnull Project project,
        @Nonnull @GrModifier.ModifierConstant String[] modifiers,
        @Nonnull String fieldName
    ) {
        JVMElementFactory factory = JVMElementFactories.getFactory(myTargetClass.getLanguage(), project);
        if (factory == null) {
            return null;
        }

        PsiField field = factory.createField(fieldName, PsiType.INT);
        if (myTargetClass instanceof GroovyScriptClass) {
            field.getModifierList().addAnnotation(GroovyCommonClassNames.GROOVY_TRANSFORM_FIELD);
        }

        for (@GrModifier.ModifierConstant String modifier : modifiers) {
            PsiUtil.setModifierProperty(field, modifier, true);
        }
        return field;
    }
}
