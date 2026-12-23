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
package org.jetbrains.plugins.groovy.impl.refactoring.introduce.field;

import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.introduceField.IntroduceFieldHandler;
import com.intellij.java.language.codeInsight.TestFrameworks;
import com.intellij.java.language.psi.*;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.groovy.impl.localize.GroovyRefactoringLocalize;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.NameSuggestionsBox;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorBox;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.MessageBoxes;
import consulo.ui.RadioButton;
import consulo.ui.RadioGroup;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceContext;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceDialog;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceHandlerBase;
import org.jetbrains.plugins.groovy.impl.refactoring.ui.GrTypeComboBox;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElement;
import org.jetbrains.plugins.groovy.lang.psi.GroovyRecursiveElementVisitor;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrConstructorInvocation;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrField;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.literals.GrStringInjection;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrTypeDefinition;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMember;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.impl.GroovyNamesUtil;
import org.jetbrains.plugins.groovy.lang.psi.impl.PsiImplUtil;
import org.jetbrains.plugins.groovy.lang.psi.impl.synthetic.GroovyScriptClass;
import org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil;
import org.jetbrains.plugins.groovy.refactoring.introduce.StringPartInfo;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public class GrIntroduceFieldDialog extends RefactoringDialogDescriptor
    implements GrIntroduceDialog<GrIntroduceFieldSettings>, GrIntroduceFieldSettings {
    private final GrIntroduceContext myContext;
    private final PsiClass myClass;
    private final PsiElement myScope;
    private final boolean myIsStatic;
    private final boolean isInvokedInAlwaysInvokedConstructor;
    private final boolean hasLHSUsages;
    private final @Nullable String myInvokedOnLocalVar;
    private final boolean myCanBeInitializedOutsideBlock;
    private final @Nullable GrMember myContainer;

    private @Nullable EditorBox myNameField;
    private @Nullable GrTypeComboBox myTypeComboBox;
    private @Nullable RadioGroup<Init> myInitGroup;
    private @Nullable RadioButton myCurrentMethodRadioButton;
    private @Nullable RadioGroup<String> myVisibilityGroup;
    private @Nullable CheckBox myDeclareFinalCheckBox;
    private @Nullable CheckBox myReplaceAllOccurrencesCheckBox;
    private boolean myOK;

    public GrIntroduceFieldDialog(GrIntroduceContext context) {
        super(context.getProject(), IntroduceFieldHandler.REFACTORING_NAME);
        myContext = context;

        myClass = (PsiClass) context.getScope();
        myScope = myClass instanceof GroovyScriptClass ? myClass.getContainingFile() : myClass;
        myIsStatic = GrIntroduceFieldHandler.shouldBeStatic(context.getPlace(), myScope);

        myCanBeInitializedOutsideBlock = canBeInitializedOutsideBlock(context, myClass);
        myContainer = GrIntroduceFieldHandler.getContainer(context.getPlace(), myScope);

        myInvokedOnLocalVar = context.getVar() == null ? getInvokedOnLocalVar(context.getExpression()) : context.getVar().getName();

        isInvokedInAlwaysInvokedConstructor = myContainer instanceof PsiMethod method
            && allOccurrencesInOneMethod(myContext.getOccurrences(), myScope)
            && isAlwaysInvokedConstructor(method, myClass);
        hasLHSUsages = hasLhsUsages(myContext);
    }

    @Override
    @RequiredUIAccess
    public CompletableFuture<Boolean> showAndGetAsync() {
        return showAsync().handle((value, error) -> error == null && value != null && myOK);
    }

    @Override
    protected boolean hasPreviewButton() {
        return false;
    }

    @Override
    public String getHelpId() {
        return HelpID.INTRODUCE_FIELD;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#org.jetbrains.plugins.groovy.refactoring.introduce.field.GrIntroduceFieldDialog";
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myNameField;
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        GrExpression expression = myContext.getExpression();
        GrVariable var = myContext.getVar();
        StringPartInfo stringPart = myContext.getStringPart();

        List<String> names = new ArrayList<>();
        if (var != null) {
            names.add(var.getName());
        }
        names.addAll(suggestNames());
        EditorBox nameField = NameSuggestionsBox.create(myProject, names.toArray(String[]::new), GroovyFileType.GROOVY_FILE_TYPE);
        nameField.addValueListener(event -> validateButtons());
        myNameField = nameField;

        GrTypeComboBox typeComboBox;
        if (expression != null) {
            typeComboBox = GrTypeComboBox.createTypeComboBoxFromExpression(expression);
        }
        else if (stringPart != null) {
            typeComboBox = GrTypeComboBox.createTypeComboBoxFromExpression(stringPart.getLiteral());
        }
        else {
            assert var != null;
            typeComboBox = GrTypeComboBox.createTypeComboBoxWithDefType(var.getDeclaredType(), var);
        }
        myTypeComboBox = typeComboBox;
        GrTypeComboBox.registerUpDownHint(nameField, typeComboBox);

        RadioGroup<Init> initGroup = RadioGroup.create();
        myInitGroup = initGroup;
        VerticalLayout initPanel = VerticalLayout.create();
        RadioButton currentMethod = initGroup.newButton(RefactoringLocalize.currentMethodRadio(), Init.CUR_METHOD);
        myCurrentMethodRadioButton = currentMethod;
        initPanel.add(currentMethod);
        initPanel.add(initGroup.newButton(RefactoringLocalize.fieldDeclarationRadio(), Init.FIELD_DECLARATION));
        RadioButton constructor = initGroup.newButton(RefactoringLocalize.classConstructorsRadio(), Init.CONSTRUCTOR);
        initPanel.add(constructor);
        if (TestFrameworks.getInstance().isTestClass(myClass)) {
            initPanel.add(initGroup.newButton(RefactoringLocalize.setupMethodRadio(), Init.SETUP_METHOD));
        }
        if (myClass instanceof GroovyScriptClass) {
            constructor.setEnabled(false);
        }
        if (myContainer == null) {
            currentMethod.setEnabled(false);
        }
        initGroup.setValue(currentMethod.isEnabled() ? Init.CUR_METHOD : Init.FIELD_DECLARATION);

        RadioGroup<String> visibilityGroup = RadioGroup.create();
        myVisibilityGroup = visibilityGroup;
        VerticalLayout visibilityPanel = VerticalLayout.create();
        List<RadioButton> visibilityButtons = List.of(
            visibilityGroup.newButton(RefactoringLocalize.visibilityPrivate(), PsiModifier.PRIVATE),
            visibilityGroup.newButton(RefactoringLocalize.visibilityProtected(), PsiModifier.PROTECTED),
            visibilityGroup.newButton(RefactoringLocalize.visibilityPublic(), PsiModifier.PUBLIC),
            visibilityGroup.newButton(GroovyRefactoringLocalize.visibilityProperty(), PsiModifier.PACKAGE_LOCAL)
        );
        for (RadioButton button : visibilityButtons) {
            visibilityPanel.add(button);
        }
        if (myContext.getScope() instanceof GroovyScriptClass) {
            visibilityGroup.setValue(PsiModifier.PACKAGE_LOCAL);
            for (RadioButton button : visibilityButtons) {
                button.setEnabled(false);
            }
        }
        else {
            visibilityGroup.setValue(PsiModifier.PRIVATE);
        }

        CheckBox declareFinal = CheckBox.create(RefactoringLocalize.declareFinal());
        myDeclareFinalCheckBox = declareFinal;

        CheckBox replaceAll = CheckBox.create(
            myInvokedOnLocalVar != null
                ? GroovyRefactoringLocalize.replaceAllOccurrencesAndRemoveVariable0(myInvokedOnLocalVar)
                : GroovyRefactoringLocalize.replaceAllOccurrences()
        );
        myReplaceAllOccurrencesCheckBox = replaceAll;
        if (myInvokedOnLocalVar != null) {
            if (myContext.getVar() != null) {
                replaceAll.setEnabled(false);
                replaceAll.setValue(true);
            }
        }
        else if (myContext.getOccurrences().length == 1) {
            replaceAll.setValue(false);
            replaceAll.setVisible(false);
        }

        initGroup.addValueListener(value -> optionChanged());
        visibilityGroup.addValueListener(value -> optionChanged());
        declareFinal.addValueListener(event -> optionChanged());
        replaceAll.addValueListener(event -> optionChanged());
        typeComboBox.addValueListener(this::optionChanged);

        HorizontalLayout groups = HorizontalLayout.create(Space.LARGE);
        groups.add(LabeledLayout.create(RefactoringLocalize.initializeInBorderTitle(), initPanel));
        groups.add(LabeledLayout.create(RefactoringLocalize.visibilityBorderTitle(), visibilityPanel));

        VerticalLayout layout = VerticalLayout.create(Space.SMALL);
        layout.add(FormBuilder.create()
            .addLabeled(RefactoringLocalize.columnNameType(), typeComboBox.getComponent())
            .addLabeled(GroovyRefactoringLocalize.nameLabel(), nameField)
            .build());
        layout.add(groups);
        layout.add(declareFinal);
        layout.add(replaceAll);
        return layout;
    }

    @RequiredUIAccess
    private void optionChanged() {
        RadioButton currentMethod = myCurrentMethodRadioButton;
        RadioGroup<Init> initGroup = myInitGroup;
        if (currentMethod != null && initGroup != null && myContainer != null) {
            if (replaceAllOccurrences()) {
                PsiElement anchor = GrIntroduceHandlerBase.findAnchor(myContext.getOccurrences(), myContext.getScope());
                if (anchor != null && anchor != myContext.getScope() && anchor != ((GrTypeDefinition) myContext.getScope()).getBody()) {
                    currentMethod.setEnabled(true);
                }
                else if (currentMethod.isEnabled()) {
                    currentMethod.setEnabled(false);
                    initGroup.setValue(Init.FIELD_DECLARATION, false);
                }
            }
            else if (!currentMethod.isEnabled()) {
                currentMethod.setEnabled(true);
            }
        }
        validateButtons();
    }

    @Override
    protected void canRun() throws ConfigurationException {
        String name = getName();
        if (!GroovyNamesUtil.isIdentifier(name)) {
            throw new ConfigurationException(GroovyRefactoringLocalize.nameIsWrong(name));
        }
    }

    /**
     * The problems of the chosen options are shown, but do not disable OK.
     */
    @Override
    @RequiredUIAccess
    protected void validateButtons() {
        super.validateButtons();
        if (getErrorText().isEmpty()) {
            setErrorText(collectWarnings());
        }
    }

    private LocalizeValue collectWarnings() {
        List<LocalizeValue> errors = new ArrayList<>();
        Init init = initializeIn();
        if (init == Init.CUR_METHOD && declareFinal() && !isInvokedInAlwaysInvokedConstructor) {
            errors.add(GroovyRefactoringLocalize.finalFieldCantBeInitializedInCurMethod());
        }
        if (declareFinal() && replaceAllOccurrences() && myInvokedOnLocalVar != null && hasLHSUsages) {
            errors.add(GroovyRefactoringLocalize.fieldCannotBeFinalBecauseReplacedVariableHasLhsUsages());
        }
        if (!myCanBeInitializedOutsideBlock) {
            if (init == Init.FIELD_DECLARATION) {
                errors.add(GroovyRefactoringLocalize.fieldCannotBeInitializedInFieldDeclaration());
            }
            else if (init == Init.CONSTRUCTOR) {
                errors.add(GroovyRefactoringLocalize.fieldCannotBeInitializedInConstructor());
            }
        }
        return errors.isEmpty() ? LocalizeValue.empty() : LocalizeValue.join("\n", errors.toArray(LocalizeValue[]::new));
    }

    private static boolean hasLhsUsages(GrIntroduceContext context) {
        return (context.getVar() != null || context.getExpression() instanceof GrReferenceExpression)
            && GrIntroduceHandlerBase.hasLhs(context.getOccurrences());
    }

    private static boolean isAlwaysInvokedConstructor(@Nullable PsiMethod method, PsiClass clazz) {
        if (method == null) {
            return false;
        }
        if (!method.isConstructor()) {
            return false;
        }
        PsiMethod[] constructors = clazz.getConstructors();
        if (constructors.length == 1) {
            return true;
        }
        GrConstructorInvocation invocation = PsiImplUtil.getChainingConstructorInvocation((GrMethod)method);
        if (invocation != null && invocation.isThisCall()) {
            return false;
        }

        for (PsiMethod constructor : constructors) {
            if (constructor == method) {
                continue;
            }
            GrConstructorInvocation inv = PsiImplUtil.getChainingConstructorInvocation((GrMethod)constructor);
            if (inv == null || inv.isSuperCall()) {
                return false;
            }
        }
        return true;
    }

    private static boolean allOccurrencesInOneMethod(PsiElement[] occurrences, PsiElement scope) {
        if (occurrences.length == 0) {
            return true;
        }
        GrMember container = GrIntroduceFieldHandler.getContainer(occurrences[0], scope);
        if (container == null) {
            return false;
        }
        for (int i = 1; i < occurrences.length; i++) {
            GrMember other = GrIntroduceFieldHandler.getContainer(occurrences[i], scope);
            if (other != container) {
                return false;
            }
        }
        return true;
    }

    @Override
    public GrIntroduceFieldSettings getSettings() {
        return this;
    }

    @Override
    public LinkedHashSet<String> suggestNames() {
        return new GrFieldNameSuggester(myContext, new GroovyFieldValidator(myContext), false).suggestNames();
    }

    @Override
    public boolean declareFinal() {
        CheckBox declareFinal = myDeclareFinalCheckBox;
        return declareFinal != null && declareFinal.getValueOrError();
    }

    @Override
    public Init initializeIn() {
        RadioGroup<Init> initGroup = myInitGroup;
        Init init = initGroup == null ? null : initGroup.getValue();
        return init == null ? Init.FIELD_DECLARATION : init;
    }

    @Override
    public String getVisibilityModifier() {
        RadioGroup<String> visibilityGroup = myVisibilityGroup;
        String visibility = visibilityGroup == null ? null : visibilityGroup.getValue();
        return visibility == null ? PsiModifier.PRIVATE : visibility;
    }

    @Override
    public boolean isStatic() {
        return myIsStatic;
    }

    @Override
    public boolean removeLocalVar() {
        return myInvokedOnLocalVar != null && replaceAllOccurrences();
    }

    @Override
    public String getName() {
        EditorBox nameField = myNameField;
        String name = nameField == null ? null : nameField.getValue();
        return name == null ? "" : name;
    }

    @Override
    public boolean replaceAllOccurrences() {
        CheckBox replaceAll = myReplaceAllOccurrencesCheckBox;
        return replaceAll != null && replaceAll.getValueOrError();
    }

    @Override
    public @Nullable PsiType getSelectedType() {
        GrTypeComboBox typeComboBox = myTypeComboBox;
        return typeComboBox == null ? null : typeComboBox.getSelectedType();
    }

    private static @Nullable String getInvokedOnLocalVar(GrExpression expression) {
        if (expression instanceof GrReferenceExpression referenceExpression
            && referenceExpression.resolve() instanceof GrVariable variable
            && PsiUtil.isLocalVariable(variable)) {
            return variable.getName();
        }
        return null;
    }

    private static boolean canBeInitializedOutsideBlock(GrIntroduceContext context, PsiClass clazz) {
        StringPartInfo part = context.getStringPart();
        GrExpression expression = context.getExpression();

        if (expression != null) {
            expression = (GrExpression)PsiUtil.skipParentheses(expression, false);
            if (expression == null) {
                return false;
            }

            if (expression instanceof GrReferenceExpression referenceExpression
                && referenceExpression.resolve() instanceof GrVariable variable
                && PsiUtil.isLocalVariable(variable)) {
                expression = variable.getInitializerGroovy();
                if (expression == null) {
                    return false;
                }
            }

            ExpressionChecker visitor = new ExpressionChecker(clazz, expression);
            expression.accept(visitor);
            return visitor.isResult();
        }

        if (part != null) {
            for (GrStringInjection injection : part.getInjections()) {
                GroovyPsiElement scope = injection.getExpression() != null ? injection.getExpression() : injection.getClosableBlock();
                assert scope != null;
                ExpressionChecker visitor = new ExpressionChecker(clazz, scope);
                scope.accept(visitor);
                if (!visitor.isResult()) {
                    return visitor.isResult();
                }
            }
            return true;
        }
        else {
            return false;
        }
    }

    private static class ExpressionChecker extends GroovyRecursiveElementVisitor {
        private final PsiClass myClass;
        private final PsiElement myScope;

        private boolean result = true;

        private ExpressionChecker(PsiClass aClass, PsiElement scope) {
            myClass = aClass;
            myScope = scope;
        }

        @Override
        public void visitReferenceExpression(GrReferenceExpression refExpr) {
            super.visitReferenceExpression(refExpr);
            PsiElement resolved = refExpr.resolve();
            if (!(resolved instanceof GrVariable)) {
                return;
            }
            if (resolved instanceof GrField field
                && myClass.getManager().areElementsEquivalent(myClass, field.getContainingClass())) {
                return;
            }
            if (resolved instanceof PsiParameter parameter
                && PsiTreeUtil.isAncestor(myScope, parameter.getDeclarationScope(), false)) {
                return;
            }
            result = false;
        }

        private boolean isResult() {
            return result;
        }

    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        String name = getName();
        if (myClass.findFieldByName(name, true) == null) {
            finishOK();
            return;
        }
        UIAccess uiAccess = UIAccess.current();
        MessageBoxes.yesNo()
            .asWarning()
            .title(IntroduceFieldHandler.REFACTORING_NAME)
            .text(RefactoringLocalize.fieldExists(name, myClass.getQualifiedName()))
            .showAsync(myProject)
            .whenCompleteAsync((yes, error) -> {
                if (Boolean.TRUE.equals(yes)) {
                    finishOK();
                }
            }, uiAccess);
    }

    @RequiredUIAccess
    private void finishOK() {
        myOK = true;
        closeOKAction();
    }
}
