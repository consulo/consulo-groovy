/*
 * Copyright 2000-2011 JetBrains s.r.o.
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

import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.document.RangeMarker;
import consulo.document.util.TextRange;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.ast.IElementType;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.util.lang.StringUtil;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.codeStyle.GroovyCodeStyle;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;
import org.jetbrains.plugins.groovy.lang.lexer.TokenSets;

import java.util.List;

import static org.jetbrains.plugins.groovy.impl.formatter.GeeseUtil.*;

/**
 * @author Max Medvedev
 */
public class ConvertToGeeseBracesIntention extends Intention {
    private static final Logger LOG = Logger.getInstance(ConvertToGeeseBracesIntention.class);

    @Override
    public String getId() {
        return "groovy.ConvertToGeeseBracesIntention";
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
        return GroovyIntentionLocalize.intentionConvertToGeeseBracesDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionConvertToGeeseBracesBefore(),
            GroovyIntentionLocalize.intentionConvertToGeeseBracesAfter()
        ));
    }

    private static final PsiElementPredicate MY_PREDICATE = element -> {
        if (element.getLanguage() != GroovyFileType.GROOVY_LANGUAGE) {
            return false;
        }
        if (!GroovyCodeStyle.of(element).get(GroovyCodeStyle.USE_FLYING_GEESE_BRACES)) {
            return false;
        }

        IElementType elementType = element.getNode().getElementType();
        if (TokenSets.WHITE_SPACES_SET.contains(elementType)) {
            element = PsiTreeUtil.prevLeaf(element);
        }

        if (!isClosureRBrace(element) || !isClosureContainLF(element)) {
            return false;
        }

        TextRange range = findRange(element);

        return StringUtil.contains(element.getContainingFile().getText(), range.getStartOffset(), range.getEndOffset(), '\n');
    };

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.convertToGeeseBracesIntentionName();
    }

    @Nullable
    private static PsiElement getPrev(PsiElement element) {
        PsiElement prev = getPreviousNonWhitespaceToken(element);
        if (prev != null && prev.getNode().getElementType() == GroovyTokenTypes.mNLS) {
            prev = getPreviousNonWhitespaceToken(prev);
        }
        return prev;
    }

    @Nullable
    private static PsiElement getNext(PsiElement element) {
        PsiElement next = getNextNonWhitespaceToken(element);
        if (next != null && next.getNode().getElementType() == GroovyTokenTypes.mNLS) {
            next = getNextNonWhitespaceToken(next);
        }
        return next;
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        IElementType elementType = element.getNode().getElementType();
        if (TokenSets.WHITE_SPACES_SET.contains(elementType)) {
            element = PsiTreeUtil.prevLeaf(element);
        }
        LOG.assertTrue(isClosureRBrace(element) && isClosureContainLF(element));

        PsiFile file = element.getContainingFile();
        Document document = file.getViewProvider().getDocument();

        TextRange textRange = findRange(element);
        int startOffset = textRange.getStartOffset();
        int endOffset = textRange.getEndOffset();

        RangeMarker rangeMarker = document.createRangeMarker(textRange);

        String text = document.getText();
        for (int i = endOffset - 1; i >= startOffset; i--) {
            if (text.charAt(i) == '\n') {
                document.deleteString(i, i + 1);
            }
        }

        CodeStyleManager.getInstance(project).reformatText(file, rangeMarker.getStartOffset(), rangeMarker.getEndOffset());
    }

    @RequiredReadAction
    private static TextRange findRange(PsiElement element) {
        PsiElement first = null;
        PsiElement last = null;
        for (PsiElement cur = element; isClosureRBrace(cur) && isClosureContainLF(cur); cur = getNext(cur)) {
            last = cur;
        }

        for (PsiElement cur = element; isClosureRBrace(cur) && isClosureContainLF(cur); cur = getPrev(cur)) {
            first = cur;
        }

        LOG.assertTrue(first != null);
        LOG.assertTrue(last != null);

        return new TextRange(first.getTextRange().getStartOffset(), last.getTextRange().getEndOffset());
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return MY_PREDICATE;
    }
}
