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

import com.intellij.java.impl.codeInsight.intention.impl.CreateClassDialog;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.PsiParameter;
import com.intellij.java.language.psi.PsiType;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.groovy.localize.GroovyLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.DialogWrapper;
import consulo.ui.ex.awt.Messages;
import consulo.ui.ex.awt.UIUtil;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.codeInspection.utils.ControlFlowUtils;
import org.jetbrains.plugins.groovy.impl.actions.GroovyTemplates;
import org.jetbrains.plugins.groovy.impl.annotator.intentions.CreateClassActionBase;
import org.jetbrains.plugins.groovy.impl.codeStyle.GrReferenceAdjuster;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.IntentionUtils;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.impl.lang.GrCreateClassKind;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFileBase;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.GroovyResolveResult;
import org.jetbrains.plugins.groovy.lang.psi.api.auxiliary.GrListOrMap;
import org.jetbrains.plugins.groovy.lang.psi.api.auxiliary.modifiers.GrModifier;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrField;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.arguments.GrArgumentLabel;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.arguments.GrArgumentList;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.arguments.GrNamedArgument;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrClosableBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.branch.GrReturnStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrMethodCall;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameter;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrTypeDefinition;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.impl.signatures.GrClosureSignatureUtil;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.TypesUtil;
import org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil;

import java.util.List;
import java.util.Map;

/**
 * @author Maxim.Medvedev
 */
public class ConvertMapToClassIntention extends Intention {
    private static final Logger LOG = Logger.getInstance(ConvertMapToClassIntention.class);

    @Override
    public String getId() {
        return "groovy.ConvertMapToClassIntention";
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
        return GroovyIntentionLocalize.intentionConvertMapToClassDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionConvertMapToClassBefore(),
            GroovyIntentionLocalize.intentionConvertMapToClassAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.convertMapToClassIntentionName();
    }

    @Override
    @RequiredWriteAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        GrListOrMap map = (GrListOrMap) element;
        GrNamedArgument[] namedArguments = map.getNamedArguments();
        LOG.assertTrue(map.getInitializers().length == 0);
        PsiFile file = map.getContainingFile();
        String packageName = file instanceof GroovyFileBase fileBase ? fileBase.getPackageName() : "";

        CreateClassDialog dialog = new CreateClassDialog(
            project,
            GroovyLocalize.createClassFamilyName(),
            "",
            packageName,
            GrCreateClassKind.CLASS,
            true,
            element.getModule()
        );
        dialog.show();
        if (dialog.getExitCode() != DialogWrapper.OK_EXIT_CODE) {
            return;
        }

        boolean replaceReturnType = checkForReturnFromMethod(map);
        boolean variableDeclaration = checkForVariableDeclaration(map);
        GrParameter methodParameter = checkForMethodParameter(map);

        String qualifiedClassName = dialog.getClassName();
        String selectedPackageName = StringUtil.getPackageName(qualifiedClassName);
        String shortName = StringUtil.getShortName(qualifiedClassName);

        GrTypeDefinition typeDefinition = createClass(project, namedArguments, selectedPackageName, shortName);
        PsiClass generatedClass = CreateClassActionBase.createClassByType(
            dialog.getTargetDirectory(),
            typeDefinition.getName(),
            PsiManager.getInstance(project),
            map,
            GroovyTemplates.GROOVY_CLASS,
            true
        );
        PsiClass replaced = (PsiClass) generatedClass.replace(typeDefinition);
        replaceMapWithClass(project, map, replaced, replaceReturnType, variableDeclaration, methodParameter);
    }

    @RequiredWriteAction
    public static void replaceMapWithClass(
        Project project,
        GrListOrMap map,
        PsiClass generatedClass,
        boolean replaceReturnType,
        boolean variableDeclaration,
        GrParameter parameter
    ) {
        JavaCodeStyleManager.getInstance(project).shortenClassReferences(generatedClass);

        String text = map.getText();
        int begin = 0;
        int end = text.length();
        if (text.startsWith("[")) {
            begin++;
        }
        if (text.endsWith("]")) {
            end--;
        }
        GrExpression newExpression = GroovyPsiElementFactory.getInstance(project).createExpressionFromText(
            "new " + generatedClass.getQualifiedName() + "(" + text.substring(begin, end) + ")"
        );
        GrExpression replacedNewExpression = ((GrExpression) map.replace(newExpression));

        if (replaceReturnType) {
            PsiType type = replacedNewExpression.getType();
            GrMethod method = PsiTreeUtil.getParentOfType(replacedNewExpression, GrMethod.class, true,
                GrClosableBlock.class
            );
            LOG.assertTrue(method != null);
            GrReferenceAdjuster.shortenAllReferencesIn(method.setReturnType(type));
        }

        if (variableDeclaration) {
            PsiElement parent = PsiUtil.skipParentheses(replacedNewExpression.getParent(), true);
            ((GrVariable) parent).setType(replacedNewExpression.getType());
        }
        if (parameter != null) {
            parameter.setType(newExpression.getType());
        }

        JavaCodeStyleManager.getInstance(project).shortenClassReferences(replacedNewExpression);

        IntentionUtils.positionCursor(project, generatedClass.getContainingFile(), generatedClass);
    }

    @RequiredUIAccess
    public static boolean checkForReturnFromMethod(GrExpression replacedNewExpression) {
        PsiElement parent = PsiUtil.skipParentheses(replacedNewExpression.getParent(), true);
        GrMethod method = PsiTreeUtil.getParentOfType(replacedNewExpression, GrMethod.class, true, GrClosableBlock.class);
        if (method == null) {
            return false;
        }

        if (!(parent instanceof GrReturnStatement)) { //check for return expression
            List<GrStatement> returns = ControlFlowUtils.collectReturns(method.getBlock());
            PsiElement expr = PsiUtil.skipParentheses(replacedNewExpression, true);
            if (!(returns.contains(expr))) {
                return false;
            }
        }
        return !(!Application.get().isUnitTestMode() && Messages.showYesNoDialog(
                replacedNewExpression.getProject(),
                GroovyIntentionLocalize.doYouWantToChangeMethodReturnType(method.getName()).get(),
                GroovyIntentionLocalize.convertMapToClassIntentionName().get(),
                UIUtil.getQuestionIcon()
            ) != Messages.YES);
    }

    @RequiredUIAccess
    public static boolean checkForVariableDeclaration(GrExpression replacedNewExpression) {
        PsiElement parent = PsiUtil.skipParentheses(replacedNewExpression.getParent(), true);
        if (parent instanceof GrVariable variable
            && !(variable instanceof GrField)
            && !(variable instanceof GrParameter)
            && variable.getDeclaredType() != null
            && replacedNewExpression.getType() != null) {
            if (Application.get().isUnitTestMode() || Messages.showYesNoDialog(
                replacedNewExpression.getProject(),
                GroovyIntentionLocalize.doYouWantToChangeVariableType(variable.getName()).get(),
                GroovyIntentionLocalize.convertMapToClassIntentionName().get(),
                UIUtil.getQuestionIcon()
            ) == Messages.YES) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    @RequiredReadAction
    private static GrParameter getParameterByArgument(GrExpression arg) {
        if (!(PsiUtil.skipParentheses(arg.getParent(), true) instanceof GrArgumentList argList)) {
            return null;
        }

        if (!(argList.getParent() instanceof GrMethodCall methodCall)) {
            return null;
        }

        if (!(methodCall.getInvokedExpression() instanceof GrReferenceExpression ref)) {
            return null;
        }

        GroovyResolveResult resolveResult = ref.advancedResolve();
        if (resolveResult == null) {
            return null;
        }

        GrClosableBlock[] closures = methodCall.getClosureArguments();
        Map<GrExpression, Pair<PsiParameter, PsiType>> mapToParams = GrClosureSignatureUtil.mapArgumentsToParameters(
            resolveResult,
            arg,
            false,
            false,
            argList.getNamedArguments(),
            argList.getExpressionArguments(),
            closures
        );
        if (mapToParams == null) {
            return null;
        }

        Pair<PsiParameter, PsiType> parameterPair = mapToParams.get(arg);
        PsiParameter parameter = parameterPair == null ? null : parameterPair.getFirst();

        return parameter instanceof GrParameter ? ((GrParameter) parameter) : null;
    }

    @Nullable
    @RequiredUIAccess
    public static GrParameter checkForMethodParameter(GrExpression map) {
        GrParameter parameter = getParameterByArgument(map);
        if (parameter == null) {
            return null;
        }
        PsiElement parent = parameter.getParent().getParent();
        if (!(parent instanceof PsiMethod)) {
            return null;
        }
        PsiMethod method = (PsiMethod) parent;
        if (Application.get().isUnitTestMode() || Messages.showYesNoDialog(
            map.getProject(),
            GroovyIntentionLocalize.doYouWantToChangeTypeOfParameterInMethod(parameter.getName(), method.getName()).get(),
            GroovyIntentionLocalize.convertMapToClassIntentionName().get(),
            UIUtil.getQuestionIcon()
        ) == Messages.YES) {
            return parameter;
        }
        return null;
    }

    @RequiredReadAction
    public static GrTypeDefinition createClass(
        Project project,
        GrNamedArgument[] namedArguments,
        String packageName,
        String className
    ) {
        StringBuilder classText = new StringBuilder();
        if (!packageName.isEmpty()) {
            classText.append("package ").append(packageName).append('\n');
        }
        classText.append("class ").append(className).append(" {\n");
        for (GrNamedArgument argument : namedArguments) {
            String fieldName = argument.getLabelName();
            GrExpression expression = argument.getExpression();
            LOG.assertTrue(expression != null);

            PsiType type = TypesUtil.unboxPrimitiveTypeWrapper(expression.getType());
            if (type != null) {
                classText.append(type.getCanonicalText());
            }
            else {
                classText.append(GrModifier.DEF);
            }
            classText.append(' ').append(fieldName).append('\n');
        }
        classText.append('}');
        return GroovyPsiElementFactory.getInstance(project).createTypeDefinition(classText.toString());
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new MyPredicate();
    }

    static class MyPredicate implements PsiElementPredicate {
        @Override
        @RequiredReadAction
        public boolean satisfiedBy(PsiElement element) {
            if (!(element instanceof GrListOrMap map)) {
                return false;
            }
            GrNamedArgument[] namedArguments = map.getNamedArguments();
            GrExpression[] initializers = map.getInitializers();
            if (initializers.length != 0) {
                return false;
            }

            for (GrNamedArgument argument : namedArguments) {
                GrArgumentLabel label = argument.getLabel();
                GrExpression expression = argument.getExpression();
                if (label == null || expression == null) {
                    return false;
                }
                if (label.getName() == null) {
                    return false;
                }
            }
            return true;
        }
    }

    @Nonnull
    @Override
    @RequiredReadAction
    protected IntentionPreviewInfo generatePreview(IntentionContext previewContext) {
        return IntentionPreviewInfo.EMPTY;
    }
}
