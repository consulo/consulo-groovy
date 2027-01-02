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
package org.jetbrains.plugins.groovy.impl.intentions.conversions.strings;

import consulo.annotation.access.RequiredReadAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.codeEditor.Editor;
import consulo.document.util.TextRange;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.ast.ASTNode;
import consulo.language.ast.IElementType;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.refactoring.introduce.IntroduceTargetChooser;
import consulo.language.psi.PsiElement;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;
import org.jetbrains.plugins.groovy.lang.parser.GroovyElementTypes;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrBinaryExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrLiteral;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrString;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.literals.GrLiteralImpl;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.literals.GrStringImpl;
import org.jetbrains.plugins.groovy.lang.psi.util.GrStringUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * @author Max Medvedev
 */
public class ConvertStringToMultilineIntention extends Intention {
    private static final Logger LOG = Logger.getInstance(ConvertStringToMultilineIntention.class);

    public static final LocalizeValue hint = GroovyIntentionLocalize.convertStringToMultilineIntentionName();

    @Override
    public String getId() {
        return "groovy.ConvertStringToMultilineIntention";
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
        return GroovyIntentionLocalize.intentionConvertStringToMultilineDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionConvertStringToMultilineBefore(),
            GroovyIntentionLocalize.intentionConvertStringToMultilineAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.convertStringToMultilineIntentionName();
    }

    @Override
    @RequiredUIAccess
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor)
        throws IncorrectOperationException {
        List<GrExpression> expressions;
        if (editor.getSelectionModel().hasSelection()) {
            expressions = Collections.singletonList(((GrExpression) element));
        }
        else {
            expressions = ReadAction.compute(() -> collectExpressions(element));
        }

        if (expressions.size() == 1) {
            invokeImpl(expressions.get(0), project, editor);
        }
        else if (Application.get().isUnitTestMode()) {
            invokeImpl(expressions.get(expressions.size() - 1), project, editor);
        }
        else {
            Consumer<GrExpression> callback = selectedValue -> invokeImpl(selectedValue, project, editor);
            Function<GrExpression, String> renderer = PsiElement::getText;
            IntroduceTargetChooser.showChooser(editor, expressions, callback, renderer);
        }
    }

    @Nonnull
    @RequiredReadAction
    private static List<GrExpression> collectExpressions(@Nonnull PsiElement element) {
        assert element instanceof GrExpression;
        List<GrExpression> result = new ArrayList<>();
        result.add((GrExpression) element);
        while (element.getParent() instanceof GrBinaryExpression) {
            GrBinaryExpression binary = (GrBinaryExpression) element.getParent();
            if (!isAppropriateBinary(binary, element)) {
                break;
            }

            result.add(binary);
            element = binary;
        }
        return result;
    }

    @RequiredReadAction
    private static boolean isAppropriateBinary(@Nonnull GrBinaryExpression binary, @Nullable PsiElement prevChecked) {
        if (binary.getOperationTokenType() == GroovyTokenTypes.mPLUS) {
            GrExpression left = binary.getLeftOperand();
            GrExpression right = binary.getRightOperand();
            if ((left != prevChecked || containsOnlyLiterals(right)) &&
                (right != prevChecked || containsOnlyLiterals(left))) {
                return true;
            }
        }

        return false;
    }

    @RequiredReadAction
    private static boolean containsOnlyLiterals(@Nullable GrExpression expression) {
        if (expression instanceof GrLiteral) {
            String text = expression.getText();
            if ("'".equals(GrStringUtil.getStartQuote(text))) {
                return true;
            }
            if ("\"".equals(GrStringUtil.getStartQuote(text))) {
                return true;
            }
        }
        else if (expression instanceof GrBinaryExpression binaryExpr) {
            IElementType type = binaryExpr.getOperationTokenType();
            if (type != GroovyTokenTypes.mPLUS) {
                return false;
            }

            GrExpression left = binaryExpr.getLeftOperand();
            GrExpression right = binaryExpr.getRightOperand();

            return containsOnlyLiterals(left) && containsOnlyLiterals(right);
        }

        return false;
    }

    @Nonnull
    private static List<GrLiteral> collectOperands(@Nullable PsiElement element, @Nonnull List<GrLiteral> initial) {
        if (element instanceof GrLiteral literal) {
            initial.add(literal);
        }
        else if (element instanceof GrBinaryExpression binaryExpr) {
            collectOperands(binaryExpr.getLeftOperand(), initial);
            collectOperands(binaryExpr.getRightOperand(), initial);
        }
        return initial;
    }

    @RequiredUIAccess
    private void invokeImpl(@Nonnull GrExpression element, @Nonnull Project project, @Nonnull Editor editor) {
        List<GrLiteral> literals = collectOperands(element, new ArrayList<>());
        if (literals.size() == 0) {
            return;
        }

        StringBuilder buffer = prepareNewLiteralText(literals);

        CommandProcessor.getInstance().newCommand()
            .project(project)
            .name(getName())
            .inWriteAction()
            .run(() -> {
                try {
                    int offset = editor.getCaretModel().getOffset();
                    TextRange range = element.getTextRange();
                    int shift;
                    if (editor.getSelectionModel().hasSelection()) {
                        shift = 0;
                    }
                    else if (range.getStartOffset() == offset) {
                        shift = 0;
                    }
                    else if (range.getEndOffset() == offset + 1) {
                        shift = -2;
                    }
                    else {
                        shift = 2;
                    }

                    GrExpression newLiteral =
                        GroovyPsiElementFactory.getInstance(project).createExpressionFromText(buffer.toString());

                    element.replaceWithExpression(newLiteral, true);

                    if (shift != 0) {
                        editor.getCaretModel().moveToOffset(editor.getCaretModel().getOffset() + shift);
                    }
                }
                catch (IncorrectOperationException e) {
                    LOG.error(e);
                }
            });
    }

    @RequiredReadAction
    private static StringBuilder prepareNewLiteralText(List<GrLiteral> literals) {
        String quote = !containsInjections(literals) && literals.get(0).getText().startsWith("'") ? "'''" : "\"\"\"";

        StringBuilder buffer = new StringBuilder();
        buffer.append(quote);

        for (GrLiteral literal : literals) {
            if (literal instanceof GrLiteralImpl) {
                appendSimpleStringValue(literal, buffer, quote);
            }
            else {
                GrStringImpl gstring = (GrStringImpl) literal;
                for (ASTNode child = gstring.getNode().getFirstChildNode(); child != null; child = child.getTreeNext()) {
                    if (child.getElementType() == GroovyTokenTypes.mGSTRING_CONTENT) {
                        appendSimpleStringValue(child.getPsi(), buffer, "\"\"\"");
                    }
                    else if (child.getElementType() == GroovyElementTypes.GSTRING_INJECTION) {
                        buffer.append(child.getText());
                    }
                }
            }
        }

        buffer.append(quote);
        return buffer;
    }

    private static boolean containsInjections(@Nonnull List<GrLiteral> literals) {
        for (GrLiteral literal : literals) {
            if (literal instanceof GrString && ((GrString) literal).getInjections().length > 0) {
                return true;
            }
        }
        return false;
    }

    @RequiredReadAction
    private static void appendSimpleStringValue(PsiElement element, StringBuilder buffer, String quote) {
        String text = GrStringUtil.removeQuotes(element.getText());
        int position = buffer.length();
        if ("'''".equals(quote)) {
            GrStringUtil.escapeAndUnescapeSymbols(text, "", "'n", buffer);
            GrStringUtil.fixAllTripleQuotes(buffer, position);
        }
        else {
            GrStringUtil.escapeAndUnescapeSymbols(text, "", "\"n", buffer);
            GrStringUtil.fixAllTripleDoubleQuotes(buffer, position);
        }
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return element -> element instanceof GrLiteral
            && ("\"".equals(GrStringUtil.getStartQuote(element.getText())) || "\'".equals(GrStringUtil.getStartQuote(element.getText())))
            || element instanceof GrBinaryExpression binaryExpr && isAppropriateBinary(binaryExpr, null);
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }
}
