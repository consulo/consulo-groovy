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
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.ast.IElementType;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiComment;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;

import java.util.ArrayList;
import java.util.List;

public class ChangeToCStyleCommentIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.ChangeToCStyleCommentIntention";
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
        return GroovyIntentionLocalize.intentionChangeToCStyleCommentDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionChangeToCStyleCommentBefore(),
            GroovyIntentionLocalize.intentionChangeToCStyleCommentAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.changeToCStyleCommentIntentionName();
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new EndOfLineCommentPredicate();
    }

    @Override
    @RequiredWriteAction
    public void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        PsiComment selectedComment = (PsiComment) element;
        PsiComment firstComment = selectedComment;

        while (true) {
            PsiElement prevComment = getPrevNonWhiteSpace(firstComment);
            if (!isEndOfLineComment(prevComment)) {
                break;
            }
            firstComment = (PsiComment) prevComment;
        }
        JavaPsiFacade manager = JavaPsiFacade.getInstance(selectedComment.getProject());
        PsiElementFactory factory = manager.getElementFactory();
        String text = getCommentContents(firstComment);
        List<PsiElement> commentsToDelete = new ArrayList<>();
        PsiElement nextComment = firstComment;
        while (true) {
            nextComment = getNextNonWhiteSpace(nextComment);
            if (!isEndOfLineComment(nextComment)) {
                break;
            }
            text += nextComment.getPrevSibling().getText() + "  " //to get the whitespace for proper spacing
                + getCommentContents((PsiComment) nextComment);
            commentsToDelete.add(nextComment);
        }
        PsiComment newComment = factory.createCommentFromText("/*" + text + " */", selectedComment.getParent());
        firstComment.replace(newComment);
        for (PsiElement commentToDelete : commentsToDelete) {
            commentToDelete.delete();
        }
    }

    @Nullable
    @RequiredReadAction
    private PsiElement getNextNonWhiteSpace(PsiElement nextComment) {
        PsiElement elementToCheck = nextComment;
        while (true) {
            PsiElement sibling = elementToCheck.getNextSibling();
            if (sibling == null) {
                return null;
            }
            if (sibling.getText().trim().replace("\n", "").length() == 0) {
                elementToCheck = sibling;
            }
            else {
                return sibling;
            }
        }
    }

    @Nullable
    @RequiredReadAction
    private PsiElement getPrevNonWhiteSpace(PsiElement nextComment) {
        PsiElement elementToCheck = nextComment;
        while (true) {
            PsiElement sibling = elementToCheck.getPrevSibling();
            if (sibling == null) {
                return null;
            }
            if (sibling.getText().trim().replace("\n", "").length() == 0) {
                elementToCheck = sibling;
            }
            else {
                return sibling;
            }
        }
    }

    private boolean isEndOfLineComment(PsiElement element) {
        if (!(element instanceof PsiComment comment)) {
            return false;
        }
        IElementType tokenType = comment.getTokenType();
        return GroovyTokenTypes.mSL_COMMENT.equals(tokenType);
    }

    @RequiredReadAction
    private static String getCommentContents(PsiComment comment) {
        String text = comment.getText();
        return text.substring(2);
    }
}
