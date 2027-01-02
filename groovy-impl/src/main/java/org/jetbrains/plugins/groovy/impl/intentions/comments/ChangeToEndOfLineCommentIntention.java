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
package org.jetbrains.plugins.groovy.impl.intentions.comments;

import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiElementFactory;
import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiComment;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;

import java.util.List;

public class ChangeToEndOfLineCommentIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.ChangeToEndOfLineCommentIntention";
    }

    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{GroovyIntentionLocalize.intentionGroupComments()};
    }

    @Override
    public LocalizeValue getDescription() {
        return GroovyIntentionLocalize.intentionChangeToEndOfLineCommentDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionChangeToEndOfLineCommentBefore(),
            GroovyIntentionLocalize.intentionChangeToEndOfLineCommentAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.changeToEndOfLineCommentIntentionName();
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new CStyleCommentPredicate();
    }

    @Override
    @RequiredWriteAction
    public void processIntention(@Nonnull PsiElement element, Project project, Editor editor)
        throws IncorrectOperationException {
        PsiComment comment = (PsiComment) element;
        JavaPsiFacade manager = JavaPsiFacade.getInstance(comment.getProject());
        PsiElement parent = comment.getParent();
        assert parent != null;
        PsiElementFactory factory = manager.getElementFactory();
        String commentText = comment.getText();
        PsiElement whitespace = comment.getNextSibling();
        String text = commentText.substring(2, commentText.length() - 2);
        String[] lines = text.split("\n");
        for (int i = lines.length - 1; i >= 1; i--) {
            PsiComment nextComment = factory.createCommentFromText("//" + lines[i].trim() + '\n', parent);
            parent.addAfter(nextComment, comment);
            /*if (whitespace != null) {
                PsiElement newWhiteSpace = factory.createWhiteSpaceFromText(whitespace.getText());
                parent.addAfter(newWhiteSpace, comment);
            }*/
        }
        PsiComment newComment = factory.createCommentFromText("//" + lines[0], parent);
        comment.replace(newComment);
    }
}
