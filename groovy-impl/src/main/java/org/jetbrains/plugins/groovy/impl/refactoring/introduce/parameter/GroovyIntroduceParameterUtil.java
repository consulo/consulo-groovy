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
package org.jetbrains.plugins.groovy.impl.refactoring.introduce.parameter;

import com.intellij.java.impl.refactoring.introduceParameter.ExternalUsageInfo;
import com.intellij.java.impl.refactoring.introduceParameter.IntroduceParameterData;
import com.intellij.java.impl.refactoring.introduceParameter.IntroduceParameterUtil;
import com.intellij.java.impl.refactoring.util.ConflictsUtil;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.util.InheritanceUtil;
import consulo.annotation.access.RequiredWriteAction;
import consulo.codeEditor.Editor;
import java.util.function.Predicate;
import consulo.document.util.TextRange;
import consulo.groovy.impl.localize.GroovyRefactoringLocalize;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.RefactoringUIUtil;
import consulo.language.editor.util.PsiUtilBase;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiReference;
import consulo.language.psi.SmartPsiElementPointer;
import consulo.language.psi.scope.LocalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.usage.UsageInfo;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.MultiMap;
import consulo.util.collection.primitive.ints.IntList;
import consulo.util.collection.primitive.objects.ObjectIntMap;
import consulo.util.collection.primitive.objects.ObjectMaps;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.impl.refactoring.GrRefactoringError;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyNameSuggestionUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyRefactoringBundle;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyRefactoringUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.ExtractUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceContext;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceContextImpl;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceHandlerBase;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.field.GroovyFieldValidator;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElement;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.GroovyRecursiveElementVisitor;
import org.jetbrains.plugins.groovy.lang.psi.api.GroovyResolveResult;
import org.jetbrains.plugins.groovy.lang.psi.api.signatures.GrClosureSignature;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrParameterListOwner;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.arguments.GrArgumentList;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.arguments.GrNamedArgument;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrClosableBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrOpenBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrCall;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.path.GrMethodCallExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameter;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.impl.signatures.GrClosureSignatureUtil;
import org.jetbrains.plugins.groovy.lang.psi.util.GroovyPropertyUtils;
import org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil;
import org.jetbrains.plugins.groovy.refactoring.introduce.StringPartInfo;

import java.util.*;
import java.util.function.IntConsumer;

/**
 * @author Maxim.Medvedev
 */
public class GroovyIntroduceParameterUtil {
    private static final Logger LOG = Logger.getInstance(GroovyIntroduceParameterUtil.class);

    private GroovyIntroduceParameterUtil() {
    }

    public static PsiField[] findUsedFieldsWithGetters(GrStatement[] statements, PsiClass containingClass) {
        if (containingClass == null) {
            return PsiField.EMPTY_ARRAY;
        }
        FieldSearcher searcher = new FieldSearcher(containingClass);
        for (GrStatement statement : statements) {
            statement.accept(searcher);
        }
        return searcher.getResult();
    }

    @Nullable
    public static PsiParameter getAnchorParameter(PsiParameterList parameterList, boolean isVarArgs) {
        PsiParameter[] parameters = parameterList.getParameters();
        int length = parameters.length;
        if (isVarArgs) {
            return length > 1 ? parameters[length - 2] : null;
        }
        else {
            return length > 0 ? parameters[length - 1] : null;
        }
    }

    public static void removeParametersFromCall(
        final GrClosureSignatureUtil.ArgInfo<PsiElement>[] actualArgs,
        IntList parametersToRemove
    ) {
        parametersToRemove.forEach(new IntConsumer() {
            public void accept(int paramNum) {
                try {
                    GrClosureSignatureUtil.ArgInfo<PsiElement> actualArg = actualArgs[paramNum];
                    for (PsiElement arg : actualArg.args) {
                        arg.delete();
                    }
                }
                catch (IncorrectOperationException e) {
                    LOG.error(e);
                }
            }
        });
    }

    public static void removeParamsFromUnresolvedCall(GrCall callExpression, PsiParameter[] parameters, IntList parametersToRemove) {
        GrExpression[] arguments = callExpression.getExpressionArguments();
        GrClosableBlock[] closureArguments = callExpression.getClosureArguments();
        GrNamedArgument[] namedArguments = callExpression.getNamedArguments();

        boolean hasNamedArgs;
        if (namedArguments.length > 0) {
            if (parameters.length > 0) {
                PsiType type = parameters[0].getType();
                hasNamedArgs = InheritanceUtil.isInheritor(type, CommonClassNames.JAVA_UTIL_MAP);
            }
            else {
                hasNamedArgs = false;
            }
        }
        else {
            hasNamedArgs = false;
        }

        for (int i = parametersToRemove.size() - 1; i >= 0; i--) {
            int paramNum = parametersToRemove.get(i);
            try {
                if (paramNum == 0 && hasNamedArgs) {
                    for (GrNamedArgument namedArgument : namedArguments) {
                        namedArgument.delete();
                    }
                }
                else {
                    if (hasNamedArgs) {
                        paramNum--;
                    }
                    if (paramNum < arguments.length) {
                        arguments[paramNum].delete();
                    }
                    else if (paramNum < arguments.length + closureArguments.length) {
                        closureArguments[paramNum - arguments.length].delete();
                    }
                }
            }
            catch (IncorrectOperationException e) {
                LOG.error(e);
            }
        }
    }

    /**
     * Drops the selection and puts the caret behind the string part that was replaced by the new parameter.
     */
    @RequiredUIAccess
    public static void moveCaretAfter(SmartPsiElementPointer<GrExpression> stringPart) {
        GrExpression expr = stringPart.getElement();
        if (expr == null) {
            return;
        }
        Editor editor = PsiUtilBase.findEditor(expr);
        if (editor != null && !editor.isDisposed()) {
            editor.getSelectionModel().removeSelection();
            editor.getCaretModel().moveToOffset(expr.getTextRange().getEndOffset());
        }
    }

    public static void detectAccessibilityConflicts(
        @Nullable GroovyPsiElement elementToProcess,
        UsageInfo[] usages,
        MultiMap<PsiElement, LocalizeValue> conflicts,
        boolean replaceFieldsWithGetters,
        Project project
    ) {
        if (elementToProcess == null) {
            return;
        }

        ReferencedElementsCollector collector = new ReferencedElementsCollector();
        elementToProcess.accept(collector);
        List<PsiElement> result = collector.getResult();
        if (result.isEmpty()) {
            return;
        }

        for (UsageInfo usageInfo : usages) {
            if (!(usageInfo instanceof ExternalUsageInfo) || !IntroduceParameterUtil.isMethodUsage(usageInfo)) {
                continue;
            }

            PsiElement place = usageInfo.getElement();
            for (PsiElement element : result) {
                if (element instanceof PsiField && replaceFieldsWithGetters) {
                    //check getter access instead
                    PsiClass psiClass = ((PsiField) element).getContainingClass();
                    LOG.assertTrue(psiClass != null);
                    PsiMethod method = GroovyPropertyUtils.findGetterForField((PsiField) element);
                    if (method != null) {
                        element = method;
                    }
                }
                if (element instanceof PsiMember member
                    && !JavaPsiFacade.getInstance(project).getResolveHelper().isAccessible(member, place, null)) {
                    LocalizeValue message = RefactoringLocalize.zeroIsNotAccessibleFrom1ValueForIntroducedParameterInThatMethodCallWillBeIncorrect(
                        RefactoringUIUtil.getDescription(element, true),
                        RefactoringUIUtil.getDescription(ConflictsUtil.getContainer(place), true)
                    );
                    conflicts.putValue(element, message);
                }
            }
        }
    }

    public static void processChangedMethodCall(PsiElement element, GrIntroduceParameterSettings settings, Project project) {
        if (!(element.getParent() instanceof GrMethodCallExpression)) {
            LOG.error(element.getParent());
            return;
        }

        GrMethodCallExpression methodCall = (GrMethodCallExpression) element.getParent();

        GroovyPsiElementFactory factory = GroovyPsiElementFactory.getInstance(project);
        String name = settings.getName();
        LOG.assertTrue(name != null);
        GrExpression expression = factory.createExpressionFromText(name, null);
        GrArgumentList argList = methodCall.getArgumentList();
        PsiElement[] exprs = argList.getAllArguments();

        if (exprs.length > 0) {
            argList.addAfter(expression, exprs[exprs.length - 1]);
        }
        else {
            argList.add(expression);
        }

        removeParametersFromCall(methodCall, settings);
    }

    private static void removeParametersFromCall(GrMethodCallExpression methodCall, GrIntroduceParameterSettings settings) {
        GroovyResolveResult resolveResult = methodCall.advancedResolve();
        PsiElement resolved = resolveResult.getElement();
        LOG.assertTrue(resolved instanceof PsiMethod);
        GrClosureSignature signature = GrClosureSignatureUtil.createSignature((PsiMethod) resolved, resolveResult.getSubstitutor());
        final GrClosureSignatureUtil.ArgInfo<PsiElement>[] argInfos =
            GrClosureSignatureUtil.mapParametersToArguments(signature, methodCall);
        LOG.assertTrue(argInfos != null);
        settings.parametersToRemove().forEach(new IntConsumer() {
            @Override
            public void accept(int value) {
                List<PsiElement> args = argInfos[value].args;
                for (PsiElement arg : args) {
                    arg.delete();
                }
            }
        });
    }

    public static GrMethod generateDelegate(PsiMethod prototype, IntroduceParameterData.ExpressionWrapper initializer, Project project) {
        GroovyPsiElementFactory factory = GroovyPsiElementFactory.getInstance(project);

        GrMethod result;
        if (prototype instanceof GrMethod) {
            result = (GrMethod) prototype.copy();
        }
        else {
            StringBuilder builder = new StringBuilder();
            builder.append(prototype.getModifierList().getText()).append(' ');

            if (prototype.getReturnTypeElement() != null) {
                builder.append(prototype.getReturnTypeElement().getText());
            }
            builder.append(' ').append(prototype.getName());
            builder.append(prototype.getParameterList().getText());
            builder.append("{}");
            result = factory.createMethodFromText(builder.toString());
        }

        StringBuilder call = new StringBuilder();
        call.append("def foo(){\n");
        GrParameter[] parameters = result.getParameters();
        call.append(prototype.getName());
        if (initializer.getExpression() instanceof GrClosableBlock) {
            if (parameters.length > 0) {
                call.append('(');
                for (GrParameter parameter : parameters) {
                    call.append(parameter.getName()).append(", ");
                }
                call.replace(call.length() - 2, call.length(), ")");
            }
            call.append(initializer.getText());
        }
        else {
            call.append('(');
            for (GrParameter parameter : parameters) {
                call.append(parameter.getName()).append(", ");
            }
            call.append(initializer.getText());
            call.append(")");
        }
        call.append("\n}");
        GrOpenBlock block = factory.createMethodFromText(call.toString()).getBlock();

        result.getBlock().replace(block);
        PsiElement parent = prototype.getParent();
        GrMethod method = (GrMethod) parent.addBefore(result, prototype);
        JavaCodeStyleManager.getInstance(method.getProject()).shortenClassReferences(method);
        return method;
    }

    public static ObjectIntMap<GrParameter> findParametersToRemove(IntroduceParameterInfo helper) {
        ObjectIntMap<GrParameter> result = ObjectMaps.newObjectIntHashMap();

        TextRange range = ExtractUtil.getRangeOfRefactoring(helper);

        GrParameter[] parameters = helper.getToReplaceIn().getParameters();
        for (int i = 0; i < parameters.length; i++) {
            GrParameter parameter = parameters[i];
            if (shouldRemove(parameter, range.getStartOffset(), range.getEndOffset())) {
                result.putInt(parameter, i);
            }
        }
        return result;
    }

    private static boolean shouldRemove(GrParameter parameter, int start, int end) {
        for (PsiReference reference : ReferencesSearch.search(parameter)) {
            PsiElement element = reference.getElement();
            if (element == null) {
                continue;
            }

            int offset = element.getTextRange().getStartOffset();
            if (offset < start || end <= offset) {
                return false;
            }
        }
        return true;
    }

    static PsiElement[] getOccurrences(GrIntroduceParameterSettings settings) {
        GrParameterListOwner scope = settings.getToReplaceIn();

        GrExpression expression = settings.getExpression();
        if (expression != null) {
            PsiElement expr = PsiUtil.skipParentheses(expression, false);
            if (expr == null) {
                return PsiElement.EMPTY_ARRAY;
            }

            PsiElement[] occurrences = GroovyRefactoringUtil.getExpressionOccurrences(expr, scope);
            if (occurrences == null || occurrences.length == 0) {
                throw new GrRefactoringError(GroovyRefactoringLocalize.noOccurrencesFound());
            }
            return occurrences;
        }
        else {
            GrVariable var = settings.getVar();
            LOG.assertTrue(var != null);
            List<PsiElement> list = Collections.synchronizedList(new ArrayList<PsiElement>());
            ReferencesSearch.search(var, new LocalSearchScope(scope)).forEach(psiReference -> {
                PsiElement element = psiReference.getElement();
                if (element != null) {
                    list.add(element);
                }
                return true;
            });
            return list.toArray(new PsiElement[list.size()]);
        }
    }

    @Nullable
    @RequiredWriteAction
    public static GrExpression addClosureToCall(PsiElement initializer, GrArgumentList list) {
        if (!(initializer instanceof GrClosableBlock)) {
            return null;
        }

        PsiElement parent = list.getParent();
        if (!(parent instanceof GrMethodCallExpression)) {
            return null;
        }

        PsiElement anchor;
        GrClosableBlock[] cls = ((GrMethodCallExpression) parent).getClosureArguments();
        if (cls.length > 0) {
            anchor = cls[cls.length - 1];
        }
        else {
            anchor = list;
        }

        return (GrExpression) parent.addAfter(initializer, anchor);
    }

    @Nullable
    static GrVariable findVar(IntroduceParameterInfo info) {
        GrStatement[] statements = info.getStatements();
        if (statements.length != 1) {
            return null;
        }
        return GrIntroduceHandlerBase.findVariable(statements[0]);
    }

    @Nullable
    static GrExpression findExpr(IntroduceParameterInfo info) {
        GrStatement[] statements = info.getStatements();
        if (statements.length != 1) {
            return null;
        }
        return GrIntroduceHandlerBase.findExpression(statements[0]);
    }

    static Set<String> suggestNames(
        GrVariable var,
        GrExpression expr,
        StringPartInfo stringPart,
        GrParameterListOwner scope,
        Project project
    ) {
        if (expr != null) {
            GrIntroduceContext
                introduceContext = new GrIntroduceContextImpl(project, null, expr, var, stringPart, PsiElement.EMPTY_ARRAY, scope);
            GroovyFieldValidator validator = new GroovyFieldValidator(introduceContext);
            return new LinkedHashSet<>(Arrays.asList(GroovyNameSuggestionUtil.suggestVariableNames(expr, validator, true)));
        }
        else if (var != null) {
            GrIntroduceContext introduceContext =
                new GrIntroduceContextImpl(project, null, expr, var, stringPart, PsiElement.EMPTY_ARRAY, scope);
            GroovyFieldValidator validator = new GroovyFieldValidator(introduceContext);
            Set<String> names = new LinkedHashSet<>();
            names.add(var.getName());
            ContainerUtil.addAll(names, GroovyNameSuggestionUtil.suggestVariableNameByType(var.getType(), validator));
            return names;
        }
        else {
            Set<String> names = new LinkedHashSet<>();
            names.add("closure");
            return names;
        }
    }

    private static class FieldSearcher extends GroovyRecursiveElementVisitor {
        PsiClass myClass;
        private final List<PsiField> result = new ArrayList<PsiField>();

        private FieldSearcher(PsiClass aClass) {
            myClass = aClass;
        }

        public PsiField[] getResult() {
            return result.toArray(new PsiField[result.size()]);
        }

        @Override
        public void visitReferenceExpression(GrReferenceExpression ref) {
            super.visitReferenceExpression(ref);
            GrExpression qualifier = ref.getQualifier();
            if (!PsiUtil.isThisReference(qualifier)) {
                return;
            }

            PsiElement resolved = ref.resolve();
            if (!(resolved instanceof PsiField)) {
                return;
            }
            PsiMethod getter = GroovyPropertyUtils.findGetterForField((PsiField) resolved);
            if (getter != null) {
                result.add((PsiField) resolved);
            }
        }
    }
}
