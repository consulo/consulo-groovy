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
package org.jetbrains.plugins.groovy.impl.intentions.style;

import com.intellij.java.language.psi.PsiType;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.SingleFixIntentionTool;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.annotator.GrHighlightUtil;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrClosableBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.branch.GrReturnStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrTypeDefinition;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrTypeElement;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.TypesUtil;

import java.util.List;

/**
 * @author Max Medvedev
 */
public class AddReturnTypeFix extends SingleFixIntentionTool {
    @Override
    public String getId() {
        return "groovy.AddReturnTypeFix";
    }

    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{GroovyIntentionLocalize.intentionGroupGroovyStyle()};
    }

    @Override
    public LocalizeValue getDescription() {
        return GroovyIntentionLocalize.intentionAddReturnTypeDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionAddReturnTypeBefore(),
            GroovyIntentionLocalize.intentionAddReturnTypeAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.addReturnType();
    }

    @Override
    @RequiredReadAction
    protected @Nullable LocalizeValue getFixName(IntentionContext context) {
        Editor editor = context.editor();
        PsiFile file = context.file();
        if (editor == null) {
            return null;
        }
        int offset = editor.getCaretModel().getOffset();
        GrMethod method = findMethod(file, offset);
        if (method == null && offset > 0) {
            method = findMethod(file, offset - 1);
        }
        return method != null && !method.isConstructor() ? getName() : null;
    }

    @Nullable
    private static GrMethod findMethod(PsiFile file, int offset) {
        PsiElement at = file.findElementAt(offset);
        if (at == null) {
            return null;
        }

        if (at.getParent() instanceof GrReturnStatement) {
            GrReturnStatement returnStatement = ((GrReturnStatement) at.getParent());
            PsiElement word = returnStatement.getReturnWord();

            if (!word.getTextRange().contains(offset)) {
                return null;
            }

            GroovyPsiElement returnOwner = PsiTreeUtil.getParentOfType(returnStatement, GrClosableBlock.class, GrMethod.class);
            if (returnOwner instanceof GrMethod) {
                GrTypeElement returnTypeElement = ((GrMethod) returnOwner).getReturnTypeElementGroovy();
                if (returnTypeElement == null) {
                    return (GrMethod) returnOwner;
                }
            }

            return null;
        }

        GrMethod method = PsiTreeUtil.getParentOfType(at, GrMethod.class, false, GrTypeDefinition.class, GrClosableBlock.class);
        if (method != null && GrHighlightUtil.getMethodHeaderTextRange(method).contains(offset)) {
            if (method.getReturnTypeElementGroovy() == null) {
                return method;
            }
        }

        return null;
    }

    @Override
    protected void applyFix(IntentionContext context) {
        Project project = context.project();
        Editor editor = context.editor();
        PsiFile file = context.file();
        GrMethod method = findMethod(file, editor.getCaretModel().getOffset());
        if (method == null) {
            return;
        }

        PsiType type = method.getInferredReturnType();
        if (type == null) {
            type = PsiType.getJavaLangObject(PsiManager.getInstance(project), file.getResolveScope());
        }
        type = TypesUtil.unboxPrimitiveTypeWrapper(type);
        method.setReturnType(type);
    }

    @Override
    public boolean startInWriteAction() {
        return true;
    }
}
