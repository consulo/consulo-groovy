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
package org.jetbrains.plugins.groovy.impl.refactoring.changeSignature;

import com.intellij.java.impl.refactoring.changeSignature.JavaThrownExceptionInfo;
import com.intellij.java.impl.refactoring.changeSignature.ThrownExceptionInfo;
import com.intellij.java.impl.refactoring.util.CanonicalTypes;
import com.intellij.java.language.impl.JavaFileType;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.groovy.impl.localize.GroovyRefactoringLocalize;
import consulo.language.editor.refactoring.BaseRefactoringProcessor;
import consulo.language.editor.refactoring.changeSignature.CallerChooserBase;
import consulo.language.editor.refactoring.changeSignature.ChangeSignatureDialogBase;
import consulo.language.editor.refactoring.changeSignature.FormParameterRowEditor;
import consulo.language.editor.refactoring.changeSignature.MethodNodeBase;
import consulo.language.editor.refactoring.changeSignature.ParameterRowEditor;
import consulo.language.editor.refactoring.changeSignature.RowEditorTable;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.ui.VisibilityPanelBase;
import consulo.language.file.LanguageFileType;
import consulo.language.psi.PsiCodeFragment;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.lang.Pair;
import consulo.util.lang.StringUtil;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.impl.refactoring.ui.GroovyComboboxVisibilityPanel;
import org.jetbrains.plugins.groovy.lang.psi.api.auxiliary.modifiers.GrModifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * @author Max Medvedev
 */
public class GrChangeSignatureDialog
    extends ChangeSignatureDialogBase<GrParameterInfo, PsiMethod, String, GrMethodDescriptor, GrParameterTableModelItem> {
    private static final Logger LOG = Logger.getInstance(GrChangeSignatureDialog.class);

    private static final String INDENT = "    ";

    private final RowEditorTable<ExceptionItem> myExceptionsTable;

    public GrChangeSignatureDialog(Project project, GrMethodDescriptor method, boolean allowDelegation, PsiElement defaultValueContext) {
        super(project, method, allowDelegation, defaultValueContext);
        myExceptionsTable = new ExceptionsTable();
        myExceptionsTable.setItems(createExceptionItems());
    }

    @Override
    protected LanguageFileType getFileType() {
        return GroovyFileType.GROOVY_FILE_TYPE;
    }

    @Override
    protected GrParameterTableModelItem createItem(@Nullable GrParameterInfo parameter) {
        return GrParameterTableModelItem.create(parameter, myProject, myMethod.getMethod().getParameterList());
    }

    @Override
    @RequiredUIAccess
    protected ParameterRowEditor createRowEditor(GrParameterTableModelItem item) {
        FormParameterRowEditor editor = new FormParameterRowEditor(myProject);
        editor.addCodeFragment(GroovyRefactoringLocalize.columnNameType(), item.typeCodeFragment, JavaFileType.INSTANCE);
        editor.addText(GroovyRefactoringLocalize.columnNameName(), item.parameter.getName(), getFileType(), item.parameter::setName);
        editor.nextRow();
        editor.addCodeFragment(GroovyRefactoringLocalize.columnNameDefaultInitializer(), item.initializerCodeFragment, getFileType());

        if (item.parameter.getOldIndex() < 0) {
            editor.nextRow();
            editor.addCodeFragment(GroovyRefactoringLocalize.columnNameDefaultValue(), item.defaultValueCodeFragment, getFileType());
            CheckBox anyVar = editor.addCheckBox(
                GroovyRefactoringLocalize.columnNameUseAnyVar(),
                item.parameter.isUseAnySingleVariable(),
                item.parameter::setUseAnySingleVariable
            );
            anyVar.setEnabled(!isGenerateDelegate());
        }
        return editor;
    }

    @Override
    @RequiredUIAccess
    protected LocalizeValue getRowPresentation(GrParameterTableModelItem item) {
        String type = getFragmentText(item.typeCodeFragment);
        StringBuilder builder = new StringBuilder();
        builder.append(type.isEmpty() ? GrModifier.DEF : type).append(' ').append(item.parameter.getName());
        String initializer = getFragmentText(item.initializerCodeFragment);
        if (!initializer.isEmpty()) {
            builder.append(" = ").append(initializer);
        }
        return LocalizeValue.of(builder.toString());
    }

    @Override
    protected boolean isEmptyRow(GrParameterTableModelItem item) {
        return item.parameter.getName().isEmpty() && getFragmentText(item.typeCodeFragment).isEmpty();
    }

    @Override
    protected BaseRefactoringProcessor createRefactoringProcessor() {
        CanonicalTypes.Type type = getReturnType();
        GrChangeInfoImpl info = new GrChangeInfoImpl(
            myMethod.getMethod(),
            getVisibility(),
            type,
            getMethodName(),
            getParameters(),
            getThrownExceptions(),
            isGenerateDelegate()
        );
        return new GrChangeSignatureProcessor(myProject, info);
    }

    private ThrownExceptionInfo[] getThrownExceptions() {
        List<ExceptionItem> items = myExceptionsTable.getItems();
        ThrownExceptionInfo[] result = new ThrownExceptionInfo[items.size()];
        for (int i = 0; i < items.size(); i++) {
            result[i] = items.get(i).myInfo;
        }
        return result;
    }

    @RequiredReadAction
    private List<ExceptionItem> createExceptionItems() {
        PsiReferenceList throwsList = myMethod.getMethod().getThrowsList();
        PsiClassType[] referencedTypes = throwsList.getReferencedTypes();
        List<ExceptionItem> items = new ArrayList<>(referencedTypes.length);
        for (int i = 0; i < referencedTypes.length; i++) {
            CanonicalTypes.Type typeWrapper = CanonicalTypes.createTypeWrapper(referencedTypes[i]);
            PsiTypeCodeFragment fragment = createExceptionTypeCodeFragment(typeWrapper.getTypeText());
            typeWrapper.addImportsTo(fragment);
            items.add(new ExceptionItem(new JavaThrownExceptionInfo(i, referencedTypes[i]), fragment));
        }
        return items;
    }

    private PsiTypeCodeFragment createExceptionTypeCodeFragment(String typeText) {
        return JavaCodeFragmentFactory.getInstance(myProject)
            .createTypeCodeFragment(typeText, myMethod.getMethod().getThrowsList(), true, JavaCodeFragmentFactory.ALLOW_ELLIPSIS);
    }

    @Override
    @RequiredUIAccess
    protected List<Pair<LocalizeValue, Component>> createAdditionalTabs() {
        return List.of(Pair.create(RefactoringLocalize.changesignatureExceptionsPanelBorderTitle(), myExceptionsTable.createComponent()));
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        myExceptionsTable.closeRowEditor();
        super.doAction();
    }

    private CanonicalTypes.@Nullable Type getReturnType() {
        PsiType returnType = null;
        try {
            if (myReturnTypeCodeFragment != null) {
                returnType = ((PsiTypeCodeFragment) myReturnTypeCodeFragment).getType();
            }
        }
        catch (PsiTypeCodeFragment.TypeSyntaxException | PsiTypeCodeFragment.NoTypeException ignored) {
        }

        return returnType == null ? null : CanonicalTypes.createTypeWrapper(returnType);
    }

    @Override
    protected PsiCodeFragment createReturnTypeCodeFragment() {
        JavaCodeFragmentFactory factory = JavaCodeFragmentFactory.getInstance(myProject);
        return factory.createTypeCodeFragment(myMethod.getReturnTypeText(), myMethod.getMethod(), true, JavaCodeFragmentFactory.ALLOW_VOID);
    }

    @Override
    protected @Nullable CallerChooserBase<PsiMethod> createCallerChooser(
        LocalizeValue title,
        @Nullable MethodNodeBase<PsiMethod> previousRoot,
        Consumer<Set<PsiMethod>> callback
    ) {
        return null;
    }

    private static boolean checkType(PsiTypeCodeFragment typeCodeFragment, boolean allowEllipsis) {
        try {
            PsiType type = typeCodeFragment.getType();
            return allowEllipsis || !(type instanceof PsiEllipsisType);
        }
        catch (PsiTypeCodeFragment.TypeSyntaxException e) {
            return false;
        }
        catch (PsiTypeCodeFragment.NoTypeException e) {
            return true;
        }
    }

    @Override
    @RequiredUIAccess
    protected @Nullable LocalizeValue validateAndCommitData() {
        if (myReturnTypeCodeFragment != null && !checkType((PsiTypeCodeFragment) myReturnTypeCodeFragment, true)) {
            return GroovyRefactoringLocalize.returnTypeIsWrong();
        }

        List<GrParameterTableModelItem> parameterInfos = getItems();
        int newParameterCount = parameterInfos.size();
        for (int i = 0; i < newParameterCount; i++) {
            GrParameterTableModelItem item = parameterInfos.get(i);

            String name = item.parameter.getName();
            if (!StringUtil.isJavaIdentifier(name)) {
                return GroovyRefactoringLocalize.nameIsWrong(name);
            }

            if (!checkType((PsiTypeCodeFragment) item.typeCodeFragment, i == newParameterCount - 1)) {
                return GroovyRefactoringLocalize.typeForParameterIsIncorrect(name);
            }
            try {
                item.parameter.setType(((PsiTypeCodeFragment) item.typeCodeFragment).getType());
            }
            catch (PsiTypeCodeFragment.TypeSyntaxException e) {
                LOG.error(e);
            }
            catch (PsiTypeCodeFragment.NoTypeException e) {
                item.parameter.setType(null);
            }

            String defaultValue = getFragmentText(item.defaultValueCodeFragment);
            String initializer = getFragmentText(item.initializerCodeFragment);
            if (item.parameter.getOldIndex() < 0 && defaultValue.isEmpty() && initializer.isEmpty()) {
                return GroovyRefactoringLocalize.specifyDefaultValue(name);
            }

            item.parameter.setInitializer(initializer);
            item.parameter.setDefaultValue(defaultValue);
        }

        for (ExceptionItem exceptionItem : myExceptionsTable.getItems()) {
            PsiTypeCodeFragment typeCodeFragment = exceptionItem.myFragment;
            try {
                PsiType type = typeCodeFragment.getType();
                if (!(type instanceof PsiClassType classType)) {
                    return GroovyRefactoringLocalize.changesignatureWrongTypeForException(typeCodeFragment.getText());
                }

                PsiElementFactory factory = JavaPsiFacade.getInstance(myProject).getElementFactory();
                PsiClassType throwable = factory.createTypeByFQClassName(CommonClassNames.JAVA_LANG_THROWABLE, myMethod.getMethod().getResolveScope());
                if (!throwable.isAssignableFrom(type)) {
                    return GroovyRefactoringLocalize.changesignatureNotThrowableType(typeCodeFragment.getText());
                }
                exceptionItem.myInfo.setType(classType);
            }
            catch (PsiTypeCodeFragment.TypeSyntaxException e) {
                return GroovyRefactoringLocalize.changesignatureWrongTypeForException(typeCodeFragment.getText());
            }
            catch (PsiTypeCodeFragment.NoTypeException e) {
                return GroovyRefactoringLocalize.changesignatureNoTypeForException();
            }
        }

        return null;
    }

    @RequiredReadAction
    private static String generateParameterText(GrParameterTableModelItem item) {
        StringBuilder builder = new StringBuilder();
        String typeText = item.typeCodeFragment.getText().trim();
        if (typeText.isEmpty()) {
            typeText = GrModifier.DEF;
        }
        builder.append(typeText).append(' ');
        builder.append(item.parameter.getName());

        String initializer = item.initializerCodeFragment.getText().trim();
        if (!initializer.isEmpty()) {
            builder.append(" = ").append(initializer);
        }
        return builder.toString();
    }

    @Override
    @RequiredReadAction
    protected String calculateSignature() {
        PsiCodeFragment returnTypeFragment = myReturnTypeCodeFragment;
        String type = returnTypeFragment != null ? returnTypeFragment.getText().trim() : "";

        StringBuilder builder = new StringBuilder();
        String visibility = getVisibility();
        if (visibility != null) {
            builder.append(visibility).append(' ');
        }
        if (!type.isEmpty()) {
            builder.append(type).append(' ');
        }

        builder.append(GrChangeSignatureUtil.getNameWithQuotesIfNeeded(getMethodName(), myProject));
        builder.append('(');

        List<GrParameterTableModelItem> items = getItems();
        if (!items.isEmpty()) {
            List<String> paramsText = new ArrayList<>(items.size());
            for (GrParameterTableModelItem item : items) {
                paramsText.add(generateParameterText(item));
            }
            builder.append("\n").append(INDENT);
            builder.append(String.join(",\n" + INDENT, paramsText));
            builder.append('\n');
        }
        builder.append(')');

        List<ExceptionItem> exceptions = myExceptionsTable.getItems();
        if (!exceptions.isEmpty()) {
            builder.append("\nthrows\n");
            List<String> exceptionNames = new ArrayList<>(exceptions.size());
            for (ExceptionItem exception : exceptions) {
                exceptionNames.add(exception.myFragment.getText());
            }
            builder.append(INDENT).append(String.join(",\n" + INDENT, exceptionNames));
        }
        return builder.toString();
    }

    @Override
    @RequiredUIAccess
    protected VisibilityPanelBase<String> createVisibilityControl() {
        return new GroovyComboboxVisibilityPanel();
    }

    private static final class ExceptionItem {
        private final ThrownExceptionInfo myInfo;
        private final PsiTypeCodeFragment myFragment;

        private ExceptionItem(ThrownExceptionInfo info, PsiTypeCodeFragment fragment) {
            myInfo = info;
            myFragment = fragment;
        }
    }

    private final class ExceptionsTable extends RowEditorTable<ExceptionItem> {
        private ExceptionsTable() {
            super(GrChangeSignatureDialog.this.myProject, "changeSignatureExceptions");
        }

        @Override
        @RequiredUIAccess
        protected ExceptionItem createItem() {
            return new ExceptionItem(new JavaThrownExceptionInfo(), createExceptionTypeCodeFragment(""));
        }

        @Override
        @RequiredUIAccess
        protected ParameterRowEditor createRowEditor(ExceptionItem item) {
            FormParameterRowEditor editor = new FormParameterRowEditor(GrChangeSignatureDialog.this.myProject);
            editor.addCodeFragment(RefactoringLocalize.columnNameType(), item.myFragment, JavaFileType.INSTANCE);
            return editor;
        }

        @Override
        @RequiredUIAccess
        protected LocalizeValue getRowPresentation(ExceptionItem item) {
            return LocalizeValue.of(getFragmentText(item.myFragment));
        }

        @Override
        @RequiredUIAccess
        protected void changed() {
            updateSignature();
        }
    }
}
