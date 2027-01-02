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
package org.jetbrains.plugins.groovy.impl.intentions.control;

import com.intellij.java.impl.ide.util.MethodCellRenderer;
import com.intellij.java.impl.refactoring.changeSignature.JavaThrownExceptionInfo;
import com.intellij.java.impl.refactoring.changeSignature.ThrownExceptionInfo;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiClassType;
import com.intellij.java.language.psi.PsiMethod;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.application.util.CachedValue;
import consulo.application.util.CachedValueProvider;
import consulo.application.util.CachedValuesManager;
import consulo.codeEditor.Editor;
import consulo.codeEditor.EditorPopupHelper;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.ide.impl.ui.impl.PopupChooserBuilder;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.ui.DefaultPsiElementCellRenderer;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiModificationTracker;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.JBList;
import consulo.ui.ex.popup.JBPopup;
import consulo.usage.UsageInfo;
import consulo.util.collection.ContainerUtil;
import consulo.util.dataholder.Key;
import consulo.util.lang.StringUtil;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.impl.refactoring.DefaultGroovyVariableNameValidator;
import org.jetbrains.plugins.groovy.impl.refactoring.changeSignature.GrChangeInfoImpl;
import org.jetbrains.plugins.groovy.impl.refactoring.changeSignature.GrChangeSignatureProcessor;
import org.jetbrains.plugins.groovy.impl.refactoring.changeSignature.GrParameterInfo;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.GroovyRecursiveElementVisitor;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrField;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrClosableBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrOpenBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrAssignmentExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameter;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrTypeDefinition;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import javax.swing.*;

/**
 * @author Maxim.Medvedev
 */
public class CreateParameterForFieldIntention extends Intention {
    private static final Logger LOG =
        Logger.getInstance("org.jetbrains.plugins.groovy.intentions.control.CreateParameterForFieldIntention");
    private static final Key<CachedValue<List<GrField>>> FIELD_CANDIDATES = Key.create("Fields.candidates");

    @Override
    public String getId() {
        return "groovy.CreateParameterForFieldIntention";
    }

    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{GroovyIntentionLocalize.intentionGroupControlFlow()};
    }

    @Override
    public LocalizeValue getDescription() {
        return GroovyIntentionLocalize.intentionCreateParameterForFieldDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionCreateParameterForFieldBefore(),
            GroovyIntentionLocalize.intentionCreateParameterForFieldAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.createParameterForFieldIntentionName();
    }

    @Override
    @RequiredUIAccess
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor)
        throws IncorrectOperationException {
        List<GrField> candidates = findFieldCandidates(element);
        if (candidates != null) {
            performForConstructor(element, project, editor, candidates);
        }
        else {
            List<GrMethod> constructors = findConstructorCandidates(element);
            performForField(element, project, editor, constructors);
        }
    }

    @RequiredUIAccess
    private static void performForField(PsiElement element, Project project, Editor editor, List<GrMethod> constructors) {
        GrField field = PsiTreeUtil.getParentOfType(element, GrField.class);
        if (constructors.size() == 0) {
            return;
        }

        if (Application.get().isUnitTestMode()) {
            addParameters(constructors.iterator(), constructor -> addParameter(field, constructor, project));
            return;
        }

        JList<GrMethod> list = new JBList<>(constructors);
        list.setCellRenderer(new MethodCellRenderer(true));

        JBPopup popup = new PopupChooserBuilder(list)
            .setTitle(GroovyIntentionLocalize.createParameterForFieldIntentionName().get())
            .setMovable(true)
            .setItemChoosenCallback(() -> {
                List<GrMethod> selectedValues = new ArrayList<>(list.getSelectedValuesList());
                ContainerUtil.sort(
                    selectedValues,
                    (m1, m2) -> m2.getParameterList().getParametersCount() - m1.getParameterList().getParametersCount()
                );
                addParameters(selectedValues.iterator(), selectedValue -> {
                    LOG.assertTrue(selectedValue.isValid());
                    return addParameter(field, selectedValue, project);
                });
            })
            .createPopup();

        EditorPopupHelper.getInstance().showPopupInBestPositionFor(editor, popup);
    }

    @RequiredUIAccess
    private static void performForConstructor(PsiElement element, Project project, Editor editor, List<GrField> candidates) {
        GrMethod constructor = PsiTreeUtil.getParentOfType(element, GrMethod.class);
        if (candidates.isEmpty()) {
            return;
        }
        if (Application.get().isUnitTestMode()) {
            addParameters(candidates.iterator(), candidate -> addParameter(candidate, constructor, project));
            return;
        }
        JList<GrField> list = new JBList<>(candidates);
        list.setCellRenderer(new DefaultPsiElementCellRenderer());

        JBPopup popup = new PopupChooserBuilder(list)
            .setTitle(GroovyIntentionLocalize.createParameterForFieldIntentionName().get())
            .setMovable(true)
            .setItemChoosenCallback(() -> addParameters(new ArrayList<>(list.getSelectedValuesList()).iterator(), selectedValue -> {
                LOG.assertTrue(selectedValue.isValid());
                return addParameter(selectedValue, constructor, project);
            }))
            .createPopup();

        EditorPopupHelper.getInstance().showPopupInBestPositionFor(editor, popup);
    }

    /**
     * Adds the parameters one after another: each change of the signature starts from the constructor the previous one left.
     */
    @RequiredUIAccess
    private static <T> CompletableFuture<?> addParameters(
        Iterator<T> values,
        @RequiredUIAccess Function<T, CompletableFuture<Boolean>> addParameter
    ) {
        if (!values.hasNext()) {
            return CompletableFuture.completedFuture(null);
        }
        return addParameter.apply(values.next()).thenCompose(changed -> addParameters(values, addParameter));
    }

    @RequiredUIAccess
    private static CompletableFuture<Boolean> addParameter(final GrField selectedValue, final GrMethod constructor, final Project project) {
        List<GrParameterInfo> parameters = new ArrayList<>();
        GrParameter[] constructorParameters = constructor.getParameters();
        for (int i = 0; i < constructorParameters.length; i++) {
            parameters.add(new GrParameterInfo(constructorParameters[i], i));
        }
        String[] suggestedNames = JavaCodeStyleManager.getInstance(project)
            .suggestVariableName(VariableKind.PARAMETER, selectedValue.getName(), null, null).names;

        DefaultGroovyVariableNameValidator nameValidator =
            new DefaultGroovyVariableNameValidator(constructor, Collections.<String>emptyList(), false);
        String parameterName = ContainerUtil.find(suggestedNames, name -> nameValidator.validateName(name, false).length() > 0);

        if (parameterName == null) {
            parameterName = nameValidator.validateName(suggestedNames[0], true);
        }
        parameters.add(new GrParameterInfo(parameterName, "null", "", selectedValue.getTypeGroovy(), -1, false));

        PsiClassType[] exceptionTypes = constructor.getThrowsList().getReferencedTypes();
        ThrownExceptionInfo[] thrownExceptionInfos = new ThrownExceptionInfo[exceptionTypes.length];
        for (int i = 0; i < exceptionTypes.length; i++) {
            new JavaThrownExceptionInfo(i, exceptionTypes[i]);
        }

        final GrChangeInfoImpl grChangeInfo =
            new GrChangeInfoImpl(constructor, null, null, constructor.getName(), parameters, thrownExceptionInfos, false);

        final String finalParameterName = parameterName;
        GrChangeSignatureProcessor processor = new GrChangeSignatureProcessor(project, grChangeInfo) {
            @Override
            @RequiredWriteAction
            protected void performRefactoring(UsageInfo[] usages) {
                super.performRefactoring(usages);

                GrOpenBlock block = constructor.getBlock();
                LOG.assertTrue(block != null);
                GroovyPsiElementFactory factory = GroovyPsiElementFactory.getInstance(project);

                String text;
                if (StringUtil.equals(selectedValue.getName(), finalParameterName)) {
                    text = "this." + selectedValue.getName() + " = " + finalParameterName;
                }
                else {
                    text = selectedValue.getName() + " = " + finalParameterName;
                }

                GrStatement assignment = factory.createStatementFromText(text);
                GrStatement statement = block.addStatementBefore(assignment, null);
                GrReferenceExpression ref = (GrReferenceExpression) ((GrAssignmentExpression) statement).getLValue();
                if (!PsiManager.getInstance(project).areElementsEquivalent(ref.resolve(), selectedValue)) {
                    PsiUtil.qualifyMemberReference(ref, selectedValue, selectedValue.getName());
                }
            }
        };
        return processor.runAsync();
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new MyPredicate();
    }

    static class MyPredicate implements PsiElementPredicate {
        @Override
        public boolean satisfiedBy(PsiElement element) {
            List<GrField> candidates = findFieldCandidates(element);
            if (candidates != null && candidates.size() > 0) {
                return true;
            }
            List<GrMethod> constructors = findConstructorCandidates(element);
            return constructors != null && constructors.size() > 0;
        }
    }

    @Nullable
    private static List<GrField> findFieldCandidates(PsiElement element) {
        GrMethod constructor = PsiTreeUtil.getParentOfType(element, GrMethod.class);
        if (constructor == null || !constructor.isConstructor()) {
            return null;
        }
        if (constructor.getBlock() == null) {
            return null;
        }
        if (PsiTreeUtil.isAncestor(constructor.getBlock(), element, false)) {
            return null;
        }
        PsiClass clazz = constructor.getContainingClass();

        if (!(clazz instanceof GrTypeDefinition)) {
            return null;
        }
        return findCandidatesCached(constructor, (GrTypeDefinition) clazz);
    }

    private static List<GrField> findCandidates(GrMethod constructor, final GrTypeDefinition clazz) {
        final List<GrField> usedFields = new ArrayList<>();
        GrOpenBlock block = constructor.getBlock();
        if (block == null) {
            return usedFields;
        }

        final PsiManager manager = clazz.getManager();
        block.accept(new GroovyRecursiveElementVisitor() {
            @Override
            @RequiredReadAction
            public void visitReferenceExpression(GrReferenceExpression referenceExpression) {
                super.visitReferenceExpression(referenceExpression);
                PsiElement resolved = referenceExpression.resolve();
                if (resolved instanceof GrField field &&
                    manager.areElementsEquivalent(field.getContainingClass(), clazz) &&
                    PsiUtil.isAccessedForWriting(referenceExpression)) {
                    usedFields.add(field);
                }
            }

            @Override
            public void visitTypeDefinition(GrTypeDefinition typeDefinition) {
            }

            @Override
            public void visitClosure(GrClosableBlock closure) {
            }
        });

        List<GrField> fields = new ArrayList<>();
        for (GrField field : clazz.getFields()) {
            if (field.getInitializerGroovy() != null) {
                continue;
            }
            if (ContainerUtil.find(usedFields, o -> manager.areElementsEquivalent(o, field)) == null) {
                fields.add(field);
            }
        }

        return fields;
    }

    private static List<GrField> findCandidatesCached(GrMethod constructor, GrTypeDefinition clazz) {
        CachedValue<List<GrField>> value = constructor.getUserData(FIELD_CANDIDATES);
        if (value != null && value.getValue() != null) {
            return value.getValue();
        }
        CachedValue<List<GrField>> cachedValue = CachedValuesManager.getManager(constructor.getProject())
            .createCachedValue(() -> CachedValueProvider.Result.create(findCandidates(constructor, clazz), PsiModificationTracker.MODIFICATION_COUNT), false);
        constructor.putUserData(FIELD_CANDIDATES, cachedValue);
        return cachedValue.getValue();
    }

    @Nullable
    private static List<GrMethod> findConstructorCandidates(PsiElement element) {
        GrField field = PsiTreeUtil.getParentOfType(element, GrField.class);
        if (field == null) {
            return null;
        }
        return findConstructorCandidates(field, (GrTypeDefinition) field.getContainingClass());
    }

    private static List<GrMethod> findConstructorCandidates(GrField field, GrTypeDefinition psiClass) {
        List<GrMethod> result = new ArrayList<>();
        PsiManager manager = field.getManager();
        for (PsiMethod constructor : psiClass.getConstructors()) {
            List<GrField> fields = findCandidatesCached(((GrMethod) constructor), psiClass);
            if (ContainerUtil.find(fields, grField -> manager.areElementsEquivalent(grField, field)) != null) {
                result.add((GrMethod) constructor);
            }
        }
        return result;
    }

    @Nonnull
    @Override
    @RequiredReadAction
    protected IntentionPreviewInfo generatePreview(IntentionContext previewContext) {
        return IntentionPreviewInfo.EMPTY;
    }
}
