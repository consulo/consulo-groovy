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

import com.intellij.java.impl.psi.codeStyle.JavaCodeStyle;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiField;
import com.intellij.java.language.psi.PsiType;
import consulo.application.WriteAction;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.groovy.impl.localize.GroovyRefactoringLocalize;
import consulo.language.codeStyle.CodeStyle;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.NameSuggestionsBox;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.RadioGroup;
import consulo.ui.Size2D;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.collection.primitive.ints.IntList;
import consulo.util.collection.primitive.ints.IntLists;
import consulo.util.collection.primitive.objects.ObjectIntMap;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.impl.refactoring.HelpID;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.ExtractUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.ParameterInfo;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.ParameterTablePanel;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.closure.ExtractClosureFromClosureProcessor;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.closure.ExtractClosureFromMethodProcessor;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.closure.ExtractClosureHelperImpl;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.closure.ExtractClosureProcessorBase;
import org.jetbrains.plugins.groovy.impl.refactoring.ui.GrTypeComboBox;
import org.jetbrains.plugins.groovy.impl.settings.GroovyApplicationSettings;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrParameterListOwner;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrClosableBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameter;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.impl.GroovyNamesUtil;
import org.jetbrains.plugins.groovy.refactoring.introduce.StringPartInfo;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.intellij.java.impl.refactoring.IntroduceParameterRefactoring.*;

public class GrIntroduceParameterDialog extends RefactoringDialogDescriptor {
    private final IntroduceParameterInfo myInfo;
    private final Map<CheckBox, Integer> myToRemoveCBs = new LinkedHashMap<>();
    private final boolean myCanIntroduceSimpleParameter;

    private @Nullable GrTypeComboBox myTypeComboBox;
    private @Nullable EditorBox myNameSuggestionsField;
    private @Nullable CheckBox myDeclareFinalCheckBox;
    private @Nullable CheckBox myDelegateViaOverloadingMethodCheckBox;
    private @Nullable RadioGroup<Integer> myReplaceFieldsWithGetters;
    private @Nullable Component myGetterPanel;
    private @Nullable Component mySignaturePanel;
    private @Nullable EditorBox mySignature;
    private @Nullable CheckBox myForceReturnCheckBox;

    public GrIntroduceParameterDialog(IntroduceParameterInfo info) {
        super(info.getProject(), RefactoringLocalize.introduceParameterTitle());
        myInfo = info;
        myCanIntroduceSimpleParameter = GroovyIntroduceParameterUtil.findExpr(myInfo) != null
            || GroovyIntroduceParameterUtil.findVar(myInfo) != null
            || findStringPart() != null;
    }

    @Override
    protected boolean hasPreviewButton() {
        return false;
    }

    @Override
    public String getHelpId() {
        return HelpID.GROOVY_INTRODUCE_PARAMETER;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#org.jetbrains.plugins.groovy.refactoring.introduce.parameter.GrIntroduceParameterDialog";
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myNameSuggestionsField;
    }

    private static boolean isForceReturn() {
        return GroovyApplicationSettings.getInstance().FORCE_RETURN;
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        GrVariable var = GroovyIntroduceParameterUtil.findVar(myInfo);
        GrExpression expr = GroovyIntroduceParameterUtil.findExpr(myInfo);
        StringPartInfo stringPart = findStringPart();

        PsiType closureReturnType = inferClosureReturnType();

        GrTypeComboBox typeComboBox = createTypeComboBox(var, expr, stringPart, closureReturnType);
        myTypeComboBox = typeComboBox;

        List<String> names = new ArrayList<>();
        if (var != null) {
            names.add(var.getName());
        }
        names.addAll(suggestNames());
        EditorBox nameField = NameSuggestionsBox.create(myProject, names.toArray(String[]::new), GroovyFileType.INSTANCE);
        nameField.addValueListener(event -> validateButtons());
        myNameSuggestionsField = nameField;
        GrTypeComboBox.registerUpDownHint(nameField, typeComboBox);

        VerticalLayout north = VerticalLayout.create();
        north.add(FormBuilder.create()
            .addLabeled(RefactoringLocalize.columnNameType(), typeComboBox.getComponent())
            .addLabeled(GroovyRefactoringLocalize.nameLabel(), nameField)
            .build());

        CheckBox declareFinal = CheckBox.create(RefactoringLocalize.declareFinal(), hasFinalModifier());
        myDeclareFinalCheckBox = declareFinal;
        north.add(declareFinal);

        CheckBox delegate = CheckBox.create(RefactoringLocalize.delegationPanelDelegateViaOverloadingMethod());
        delegate.setVisible(myInfo.getToSearchFor() != null);
        if (myInfo.getToReplaceIn() instanceof GrClosableBlock) {
            delegate.setEnabled(false);
            delegate.setToolTipText(GroovyRefactoringLocalize.delegatingIsNotAllowedInClosureContext());
        }
        myDelegateViaOverloadingMethodCheckBox = delegate;
        north.add(delegate);

        GrParameter[] parameters = myInfo.getToReplaceIn().getParameters();
        ObjectIntMap<GrParameter> parametersToRemove = GroovyIntroduceParameterUtil.findParametersToRemove(myInfo);
        parametersToRemove.forEach((param, index) -> {
            CheckBox checkBox = CheckBox.create(GroovyRefactoringLocalize.removeParameter0NoLongerUsed(param.getName()), true);
            checkBox.addValueListener(event -> validateButtons());
            myToRemoveCBs.put(checkBox, index);
            north.add(checkBox);

            ParameterInfo pInfo = findParamByOldName(parameters[index].getName());
            if (pInfo != null) {
                pInfo.setPassAsParameter(false);
            }
        });

        Component getterPanel = createFieldPanel();
        myGetterPanel = getterPanel;
        north.add(getterPanel);

        Component signaturePanel = createSignaturePanel(closureReturnType);
        mySignaturePanel = signaturePanel;
        updateSignature();

        if (myCanIntroduceSimpleParameter) {
            signaturePanel.setVisible(false);
            //hide the signature panel while a simple parameter is introduced
            typeComboBox.addValueListener(() -> {
                signaturePanel.setVisible(typeComboBox.isClosureSelected());
                validateButtons();
                updateSize();
            });
        }

        DockLayout root = DockLayout.create();
        root.top(north);
        root.center(signaturePanel);
        return root;
    }

    @RequiredUIAccess
    private Component createSignaturePanel(@Nullable PsiType closureReturnType) {
        ParameterTablePanel table = new ParameterTablePanel(myInfo) {
            @Override
            @RequiredUIAccess
            protected void parametersChanged() {
                GrIntroduceParameterDialog.this.updateSignature();
                GrIntroduceParameterDialog.this.validateButtons();
            }
        };

        EditorBox signature = myProject.getApplication()
            .getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .viewer()
            .multiline()
            .fileType(GroovyFileType.GROOVY_FILE_TYPE)
            .build();
        signature.setSize(new Size2D(-1, 100));
        mySignature = signature;

        CheckBox forceReturn = CheckBox.create(GroovyRefactoringLocalize.useExplicitReturnStatement());
        if (closureReturnType == PsiType.VOID) {
            forceReturn.setEnabled(false);
            forceReturn.setValue(false);
        }
        else {
            forceReturn.setValue(isForceReturn());
        }
        myForceReturnCheckBox = forceReturn;

        DockLayout panel = DockLayout.create();
        panel.top(forceReturn);
        panel.center(LabeledLayout.create(
            GroovyRefactoringLocalize.parametersBorderTitle(),
            table.createComponent(),
            LabeledLayoutStyle.NO_INDENT
        ));
        panel.bottom(LabeledLayout.create(GroovyRefactoringLocalize.signaturePreviewBorderTitle(), signature));
        return panel;
    }

    @RequiredUIAccess
    private Component createFieldPanel() {
        RadioGroup<Integer> group = RadioGroup.create();
        myReplaceFieldsWithGetters = group;
        VerticalLayout buttons = VerticalLayout.create();
        buttons.add(group.newButton(RefactoringLocalize.doNotReplace(), REPLACE_FIELDS_WITH_GETTERS_NONE));
        buttons.add(group.newButton(RefactoringLocalize.replaceFieldsInaccessibleInUsageContext(), REPLACE_FIELDS_WITH_GETTERS_INACCESSIBLE));
        buttons.add(group.newButton(RefactoringLocalize.replaceAllFields(), REPLACE_FIELDS_WITH_GETTERS_ALL));
        group.setValue(JavaRefactoringSettings.getInstance().INTRODUCE_PARAMETER_REPLACE_FIELDS_WITH_GETTERS);

        Component panel = LabeledLayout.create(RefactoringLocalize.replaceFieldsUsedInExpressionsWithTheirGetters(), buttons);
        PsiField[] usedFields = GroovyIntroduceParameterUtil.findUsedFieldsWithGetters(myInfo.getStatements(), getContainingClass());
        panel.setVisible(usedFields.length > 0);
        return panel;
    }

    @RequiredUIAccess
    private GrTypeComboBox createTypeComboBox(
        @Nullable GrVariable var,
        @Nullable GrExpression expr,
        @Nullable StringPartInfo stringPartInfo,
        @Nullable PsiType closureReturnType
    ) {
        GrTypeComboBox box;
        if (var != null) {
            box = GrTypeComboBox.createTypeComboBoxWithDefType(var.getDeclaredType(), var);
        }
        else if (expr != null) {
            box = GrTypeComboBox.createTypeComboBoxFromExpression(expr);
        }
        else if (stringPartInfo != null) {
            box = GrTypeComboBox.createTypeComboBoxFromExpression(stringPartInfo.getLiteral());
        }
        else {
            box = GrTypeComboBox.createEmptyTypeComboBox();
        }

        box.addClosureTypesFrom(closureReturnType, myInfo.getContext());
        if (expr == null && var == null && stringPartInfo == null) {
            box.selectLast();
        }
        return box;
    }

    @RequiredUIAccess
    private @Nullable PsiType inferClosureReturnType() {
        ExtractClosureHelperImpl mockHelper =
            new ExtractClosureHelperImpl(myInfo, "__test___n_", false, IntLists.newArrayList(), false, 0, false, false);
        return WriteAction.compute(() -> ExtractClosureProcessorBase.generateClosure(mockHelper).getReturnType());
    }

    @RequiredUIAccess
    private void updateSignature() {
        EditorBox signature = mySignature;
        if (signature == null) {
            return;
        }
        StringBuilder b = new StringBuilder();
        b.append("{ ");
        String[] params = ExtractUtil.getParameterString(myInfo, false);
        for (int i = 0; i < params.length; i++) {
            if (i > 0) {
                b.append("  ");
            }
            b.append(params[i]);
            b.append('\n');
        }
        b.append(" ->\n}");
        signature.setValue(b.toString());
    }

    @Override
    protected void canRun() throws ConfigurationException {
        String text = getEnteredName();
        if (!GroovyNamesUtil.isIdentifier(text)) {
            throw new ConfigurationException(GroovyRefactoringLocalize.nameIsWrong(text));
        }

        GrTypeComboBox typeComboBox = myTypeComboBox;
        if (typeComboBox != null && typeComboBox.isClosureSelected()) {
            GrParameter[] parameters = myInfo.getToReplaceIn().getParameters();
            for (Map.Entry<CheckBox, Integer> entry : myToRemoveCBs.entrySet()) {
                if (!entry.getKey().getValueOrError()) {
                    continue;
                }

                GrParameter param = parameters[entry.getValue()];
                ParameterInfo pInfo = findParamByOldName(param.getName());
                if (pInfo == null || !pInfo.passAsParameter()) {
                    continue;
                }

                throw new ConfigurationException(
                    GroovyRefactoringLocalize.youCannotPassAsParameter0BecauseYouRemove1FromBaseMethod(pInfo.getName(), param.getName())
                );
            }
        }
    }

    private @Nullable ParameterInfo findParamByOldName(String name) {
        for (ParameterInfo info : myInfo.getParameterInfos()) {
            if (name.equals(info.getOldName())) {
                return info;
            }
        }
        return null;
    }

    private @Nullable PsiClass getContainingClass() {
        GrParameterListOwner toReplaceIn = myInfo.getToReplaceIn();
        if (toReplaceIn instanceof GrMethod method) {
            return method.getContainingClass();
        }
        return PsiTreeUtil.getContextOfType(toReplaceIn, PsiClass.class);
    }

    private boolean hasFinalModifier() {
        Boolean createFinals = JavaRefactoringSettings.getInstance().INTRODUCE_PARAMETER_CREATE_FINALS;
        return createFinals == null ? JavaCodeStyle.of(CodeStyle.getSettings(myProject)).get(JavaCodeStyle.GENERATE_FINAL_PARAMETERS) : createFinals;
    }

    private static boolean isSelected(@Nullable CheckBox checkBox) {
        return checkBox != null && checkBox.getValueOrError();
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        saveSettings();

        GrParameterListOwner toReplaceIn = myInfo.getToReplaceIn();

        GrExpression expr = GroovyIntroduceParameterUtil.findExpr(myInfo);
        GrVariable var = GroovyIntroduceParameterUtil.findVar(myInfo);
        StringPartInfo stringPart = findStringPart();

        GrTypeComboBox typeComboBox = myTypeComboBox;
        boolean closureSelected = typeComboBox != null && typeComboBox.isClosureSelected();
        PsiType selectedType = typeComboBox == null ? null : typeComboBox.getSelectedType();
        boolean declareFinal = isSelected(myDeclareFinalCheckBox);
        boolean delegate = isSelected(myDelegateViaOverloadingMethodCheckBox);
        boolean forceReturn = isSelected(myForceReturnCheckBox);

        if (closureSelected || expr == null && var == null && stringPart == null) {
            GrIntroduceParameterSettings settings = new ExtractClosureHelperImpl(
                myInfo,
                getEnteredName(),
                declareFinal,
                getParametersToRemove(),
                delegate,
                getReplaceFieldsWithGetter(),
                forceReturn,
                selectedType == null
            );
            if (toReplaceIn instanceof GrMethod) {
                invokeRefactoring(new ExtractClosureFromMethodProcessor(settings));
            }
            else {
                invokeRefactoring(new ExtractClosureFromClosureProcessor(settings));
            }
        }
        else {
            GrIntroduceParameterSettings settings = new GrIntroduceExpressionSettingsImpl(
                myInfo,
                getEnteredName(),
                declareFinal,
                getParametersToRemove(),
                delegate,
                getReplaceFieldsWithGetter(),
                expr,
                var,
                selectedType,
                forceReturn
            );
            if (toReplaceIn instanceof GrMethod) {
                invokeRefactoring(new GrIntroduceParameterProcessor(settings));
            }
            else {
                invokeRefactoring(new GrIntroduceClosureParameterProcessor(settings));
            }
        }
    }

    private String getEnteredName() {
        EditorBox nameField = myNameSuggestionsField;
        String name = nameField == null ? null : nameField.getValue();
        return name == null ? "" : name;
    }

    private void saveSettings() {
        JavaRefactoringSettings settings = JavaRefactoringSettings.getInstance();
        settings.INTRODUCE_PARAMETER_CREATE_FINALS = isSelected(myDeclareFinalCheckBox);
        Component getterPanel = myGetterPanel;
        if (getterPanel != null && getterPanel.isVisible()) {
            settings.INTRODUCE_PARAMETER_REPLACE_FIELDS_WITH_GETTERS = getReplaceFieldsWithGetter();
        }
        CheckBox forceReturn = myForceReturnCheckBox;
        Component signaturePanel = mySignaturePanel;
        if (forceReturn != null && forceReturn.isEnabled() && signaturePanel != null && signaturePanel.isVisible()) {
            GroovyApplicationSettings.getInstance().FORCE_RETURN = forceReturn.getValueOrError();
        }
    }

    public Set<String> suggestNames() {
        GrVariable var = GroovyIntroduceParameterUtil.findVar(myInfo);
        GrExpression expr = GroovyIntroduceParameterUtil.findExpr(myInfo);
        StringPartInfo stringPart = findStringPart();

        return GroovyIntroduceParameterUtil.suggestNames(var, expr, stringPart, myInfo.getToReplaceIn(), myProject);
    }

    private int getReplaceFieldsWithGetter() {
        RadioGroup<Integer> group = myReplaceFieldsWithGetters;
        Integer value = group == null ? null : group.getValue();
        return value == null ? REPLACE_FIELDS_WITH_GETTERS_NONE : value;
    }

    private IntList getParametersToRemove() {
        IntList list = IntLists.newArrayList();
        for (Map.Entry<CheckBox, Integer> entry : myToRemoveCBs.entrySet()) {
            if (entry.getKey().getValueOrError()) {
                list.add(entry.getValue());
            }
        }
        return list;
    }

    private @Nullable StringPartInfo findStringPart() {
        return myInfo.getStringPartInfo();
    }
}
