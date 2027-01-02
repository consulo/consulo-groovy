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
package org.jetbrains.plugins.groovy.impl.intentions.conversions.strings;

import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.util.MethodSignatureUtil;
import com.intellij.java.language.psi.util.TypeConversionUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.application.ReadAction;
import consulo.codeEditor.Editor;
import consulo.document.Document;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.refactoring.introduce.IntroduceTargetChooser;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.lang.ref.SimpleReference;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.ErrorUtil;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElement;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.GroovyRecursiveElementVisitor;
import org.jetbrains.plugins.groovy.lang.psi.api.GroovyResolveResult;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrBinaryExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrParenthesizedExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrLiteral;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrRegex;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrString;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.path.GrMethodCallExpression;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.TypesUtil;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.literals.GrLiteralImpl;
import org.jetbrains.plugins.groovy.lang.psi.util.GrStringUtil;
import org.jetbrains.plugins.groovy.lang.psi.util.GroovyCommonClassNames;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Maxim.Medvedev
 */
public class ConvertConcatenationToGstringIntention extends Intention {
    private static final String END_BRACE = "}";

    @Override
    public String getId() {
        return "groovy.ConvertConcatenationToGstringIntention";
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
        return GroovyIntentionLocalize.intentionConvertConcatenationToGstringDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionConvertConcatenationToGstringBefore(),
            GroovyIntentionLocalize.intentionConvertConcatenationToGstringAfter()
        ));
    }

    private static final String START_BRACE = "${";

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.convertConcatenationToGstringIntentionName();
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new MyPredicate();
    }

    @RequiredReadAction
    private static List<GrExpression> collectExpressions(PsiFile file, int offset) {
        List<GrExpression> expressions = new ArrayList<>();

        _collect(file, offset, expressions);
        if (expressions.isEmpty()) {
            _collect(file, offset, expressions);
        }
        return expressions;
    }

    @RequiredReadAction
    private static void _collect(PsiFile file, int offset, List<GrExpression> expressions) {
        PsiElement elementAtCaret = file.findElementAt(offset);
        for (GrExpression expression = PsiTreeUtil.getParentOfType(elementAtCaret, GrExpression.class);
             expression != null;
             expression = PsiTreeUtil.getParentOfType(expression, GrExpression.class)) {
            if (MyPredicate.satisfied(expression)) {
                expressions.add(expression);
            }
            else if (!expressions.isEmpty()) {
                break;
            }
        }
    }

    @Override
    public boolean startInWriteAction() {
        return false;
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        PsiFile file = element.getContainingFile();
        int offset = editor.getCaretModel().getOffset();
        List<GrExpression> expressions = ReadAction.compute(() -> collectExpressions(file, offset));

        Document document = editor.getDocument();
        if (expressions.size() == 1) {
            invokeImpl(expressions.get(0), document);
        }
        else if (expressions.size() > 0) {
            if (Application.get().isUnitTestMode()) {
                invokeImpl(expressions.get(expressions.size() - 1), document);
                return;
            }
            IntroduceTargetChooser.showChooser(
                editor,
                expressions,
                selectedValue -> invokeImpl(selectedValue, document),
                grExpression -> grExpression.getText()
            );
        }
    }

    @RequiredUIAccess
    private static void invokeImpl(PsiElement element, Document document) {
        boolean isMultiline = containsMultilineStrings((GrExpression) element);

        StringBuilder builder = new StringBuilder(element.getTextLength());
        if (element instanceof GrBinaryExpression) {
            performIntention((GrBinaryExpression) element, builder, isMultiline);
        }
        else if (element instanceof GrLiteral) {
            getOperandText((GrExpression) element, builder, isMultiline);
        }
        else {
            return;
        }

        String text = builder.toString();
        GroovyPsiElementFactory factory = GroovyPsiElementFactory.getInstance(element.getProject());
        GrExpression newExpr = factory.createExpressionFromText(GrStringUtil.addQuotes(text, true));

        Project project = element.getProject();
        CommandProcessor.getInstance().newCommand()
            .project(project)
            .document(document)
            .inWriteAction()
            .run(() -> {
                GrExpression expression = ((GrExpression) element).replaceWithExpression(newExpr, true);
                if (expression instanceof GrString) {
                    GrStringUtil.removeUnnecessaryBracesInGString((GrString) expression);
                }
            });
    }

    private static boolean containsMultilineStrings(GrExpression expr) {
        final SimpleReference<Boolean> result = SimpleReference.create(false);
        expr.accept(new GroovyRecursiveElementVisitor() {
            @Override
            @RequiredReadAction
            public void visitLiteralExpression(GrLiteral literal) {
                String quote = GrStringUtil.getStartQuote(literal.getText());
                if ("'''".equals(quote) || "\"\"\"".equals(quote)) {
                    result.set(true);
                }
            }

            @Override
            public void visitElement(GroovyPsiElement element) {
                if (!result.get()) {
                    super.visitElement(element);
                }
            }
        });
        return result.get();
    }

    @RequiredReadAction
    private static void performIntention(GrBinaryExpression expr, StringBuilder builder, boolean multiline) {
        GrExpression left = (GrExpression) skipParentheses(expr.getLeftOperand(), false);
        GrExpression right = (GrExpression) skipParentheses(expr.getRightOperand(), false);
        getOperandText(left, builder, multiline);
        getOperandText(right, builder, multiline);
    }

    @RequiredReadAction
    private static void getOperandText(@Nullable GrExpression operand, StringBuilder builder, boolean multiline) {
        if (operand instanceof GrRegex) {
            StringBuilder b = new StringBuilder();
            GrStringUtil.parseRegexCharacters(GrStringUtil.removeQuotes(operand.getText()), b, null, operand.getText().startsWith("/"));
            GrStringUtil.escapeSymbolsForGString(b, !multiline, false);
        }
        else if (operand instanceof GrString) {
            String text = GrStringUtil.removeQuotes(operand.getText());
            if (multiline && ((GrString) operand).isPlainString()) {
                StringBuilder buffer = new StringBuilder(text);
                GrStringUtil.unescapeCharacters(buffer, "\"", true);
                builder.append(buffer);
            }
            else {
                builder.append(text);
            }
        }
        else if (operand instanceof GrLiteral) {
            String text = GrStringUtil.removeQuotes(operand.getText());
            if (multiline) {
                int position = builder.length();
                GrStringUtil.escapeAndUnescapeSymbols(text, "$", "'\"", builder);
                GrStringUtil.fixAllTripleDoubleQuotes(builder, position);
            }
            else {
                GrStringUtil.escapeAndUnescapeSymbols(text, "$\"", "'", builder);
            }
        }
        else if (MyPredicate.satisfied(operand)) {
            performIntention((GrBinaryExpression) operand, builder, multiline);
        }
        else if (isToStringMethod(operand, builder)) {
            //nothing to do
        }
        else {
            builder.append(START_BRACE).append(operand == null ? "" : operand.getText()).append(END_BRACE);
        }
    }

    /**
     * append text to builder if the operand is 'something'.toString()
     */
    @RequiredReadAction
    private static boolean isToStringMethod(GrExpression operand, StringBuilder builder) {
        if (!(operand instanceof GrMethodCallExpression call)) {
            return false;
        }

        if (!(call.getInvokedExpression() instanceof GrReferenceExpression refExpr)) {
            return false;
        }

        GrExpression qualifier = refExpr.getQualifierExpression();
        if (qualifier == null) {
            return false;
        }

        GroovyResolveResult[] results = refExpr.multiResolve(false);
        if (results.length != 1) {
            return false;
        }

        if (!(results[0].getElement() instanceof PsiMethod method)) {
            return false;
        }

        PsiClass objectClass =
            JavaPsiFacade.getInstance(operand.getProject()).findClass(CommonClassNames.JAVA_LANG_OBJECT, operand.getResolveScope());
        if (objectClass == null) {
            return false;
        }

        PsiMethod[] toStringMethod = objectClass.findMethodsByName("toString", true);
        if (MethodSignatureUtil.isSubsignature(
            toStringMethod[0].getHierarchicalMethodSignature(),
            method.getHierarchicalMethodSignature()
        )) {
            builder.append(START_BRACE).append(qualifier.getText()).append(END_BRACE);
            return true;
        }
        return false;
    }

    @Nullable
    private static PsiElement skipParentheses(PsiElement element, boolean up) {
        if (up) {
            PsiElement parent = element.getParent();
            while (parent instanceof GrParenthesizedExpression parenthesizedExpr) {
                parent = parenthesizedExpr.getParent();
            }
            return parent;
        }
        else {
            while (element instanceof GrParenthesizedExpression parenthesizedExpr) {
                element = parenthesizedExpr.getOperand();
            }
            return element;
        }
    }

    private static class MyPredicate implements PsiElementPredicate {
        @Override
        @RequiredReadAction
        public boolean satisfiedBy(PsiElement element) {
            return satisfied(element);
        }

        @RequiredReadAction
        public static boolean satisfied(PsiElement element) {
            if (element instanceof GrLiteral &&
                ((GrLiteral) element).getValue() instanceof String &&
                GrLiteralImpl.getLiteralType((GrLiteral) element) != GroovyTokenTypes.mGSTRING_LITERAL) {
                return true;
            }

            if (!(element instanceof GrBinaryExpression)) {
                return false;
            }

            GrBinaryExpression binaryExpression = (GrBinaryExpression) element;
            if (!GroovyTokenTypes.mPLUS.equals(binaryExpression.getOperationTokenType())) {
                return false;
            }

            if (ErrorUtil.containsError(element)) {
                return false;
            }

            PsiType type = binaryExpression.getType();
            if (type == null) {
                return false;
            }

            PsiClassType stringType = TypesUtil.createType(CommonClassNames.JAVA_LANG_STRING, element);
            PsiClassType gstringType = TypesUtil.createType(GroovyCommonClassNames.GROOVY_LANG_GSTRING, element);
            if (!(TypeConversionUtil.isAssignable(stringType, type) || TypeConversionUtil.isAssignable(gstringType, type))) {
                return false;
            }

            return true;
        }
    }
}
