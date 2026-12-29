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
package org.jetbrains.plugins.groovy.impl.refactoring.extract.method;

import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.language.psi.*;
import consulo.disposer.Disposable;
import consulo.groovy.impl.localize.GroovyRefactoringLocalize;
import consulo.language.editor.refactoring.ui.ComboBoxVisibilityPanel;
import consulo.language.editor.refactoring.ui.ConflictsDialogDescriptor;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorBoxBuilderFactory;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.Size2D;
import consulo.ui.UIAccess;
import consulo.ui.WidthAndHeight;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.DockLayout;
import consulo.ui.layout.LabeledLayout;
import consulo.ui.layout.LabeledLayoutStyle;
import consulo.ui.layout.VerticalLayout;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.HashingStrategy;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.impl.intentions.utils.DuplicatesUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyRefactoringUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.ExtractUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.InitialInfo;
import org.jetbrains.plugins.groovy.impl.refactoring.extract.ParameterTablePanel;
import org.jetbrains.plugins.groovy.impl.refactoring.ui.GroovyComboboxVisibilityPanel;
import org.jetbrains.plugins.groovy.impl.settings.GroovyApplicationSettings;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.impl.synthetic.GroovyScriptClass;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * @author ilyas
 */
public class GroovyExtractMethodDialog extends RefactoringDialogDescriptor {
    private final ExtractMethodInfoHelper myHelper;

    private @Nullable EditorBox myNameField;
    private @Nullable CheckBox myCbSpecifyType;
    private @Nullable EditorBox mySignature;
    private @Nullable ComboBoxVisibilityPanel<String> myVisibilityPanel;
    private @Nullable CheckBox myForceReturnCheckBox;
    private boolean myOK;

    public GroovyExtractMethodDialog(InitialInfo info, PsiClass owner) {
        super(info.getProject(), GroovyExtractMethodHandler.REFACTORING_NAME);
        myHelper = new ExtractMethodInfoHelper(info, "", owner, false);
    }

    /**
     * @return whether the user pressed OK
     */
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
        return HelpID.EXTRACT_METHOD;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#org.jetbrains.plugins.groovy.refactoring.extract.method.GroovyExtractMethodDialog";
    }

    @Override
    public @Nullable WidthAndHeight getInitialSize() {
        return WidthAndHeight.ofPixel(640, 600);
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myNameField;
    }

    @Override
    @RequiredUIAccess
    protected Component createContentComponent(Disposable uiDisposable) {
        GroovyApplicationSettings settings = GroovyApplicationSettings.getInstance();

        GroovyComboboxVisibilityPanel visibilityPanel = new GroovyComboboxVisibilityPanel();
        String visibility = settings.EXTRACT_METHOD_VISIBILITY;
        visibilityPanel.setVisibility(visibility == null ? PsiModifier.PRIVATE : visibility);
        visibilityPanel.getComboBox().addValueListener(event -> {
            myHelper.setVisibility(getVisibility());
            updateSignature();
        });
        myVisibilityPanel = visibilityPanel;

        EditorBox nameField = myProject.getApplication()
            .getInstance(EditorBoxBuilderFactory.class)
            .create(myProject)
            .fileType(GroovyFileType.INSTANCE)
            .build();
        nameField.addValueListener(event -> update());
        myNameField = nameField;

        Label nameLabel = Label.create(GroovyRefactoringLocalize.nameLabel());
        nameLabel.setTarget(nameField);
        DockLayout namePanel = DockLayout.create();
        namePanel.top(nameLabel);
        namePanel.bottom(nameField);

        DockLayout visibilityAndName = DockLayout.create();
        visibilityAndName.left(visibilityPanel.getComponent());
        visibilityAndName.center(namePanel);

        CheckBox specifyType = CheckBox.create(GroovyRefactoringLocalize.specifyTypeLabel(), true);
        if (settings.EXTRACT_METHOD_SPECIFY_TYPE != null) {
            specifyType.setValue(settings.EXTRACT_METHOD_SPECIFY_TYPE);
        }
        specifyType.addValueListener(event -> {
            myHelper.setSpecifyType(specifyType.getValueOrError());
            updateSignature();
        });
        myCbSpecifyType = specifyType;

        CheckBox forceReturn = CheckBox.create(GroovyRefactoringLocalize.useExplicitReturnStatement());
        if (myHelper.getOutputType() != PsiType.VOID) {
            forceReturn.setValue(settings.FORCE_RETURN);
        }
        else {
            forceReturn.setEnabled(false);
            forceReturn.setValue(false);
        }
        myForceReturnCheckBox = forceReturn;

        myHelper.setSpecifyType(specifyType.getValueOrError());
        myHelper.setVisibility(getVisibility());

        ParameterTablePanel table = new ParameterTablePanel(myHelper) {
            @Override
            @RequiredUIAccess
            protected void parametersChanged() {
                GroovyExtractMethodDialog.this.updateSignature();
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

        VerticalLayout north = VerticalLayout.create();
        north.add(visibilityAndName);
        north.add(specifyType);

        VerticalLayout south = VerticalLayout.create();
        south.add(LabeledLayout.create(GroovyRefactoringLocalize.signaturePreviewBorderTitle(), signature));
        south.add(forceReturn);

        DockLayout root = DockLayout.create();
        root.top(north);
        root.center(LabeledLayout.create(
            GroovyRefactoringLocalize.parametersBorderTitle(),
            table.createComponent(),
            LabeledLayoutStyle.NO_INDENT
        ));
        root.bottom(south);

        update();
        return root;
    }

    private String getVisibility() {
        ComboBoxVisibilityPanel<String> visibilityPanel = myVisibilityPanel;
        String visibility = visibilityPanel == null ? null : visibilityPanel.getVisibility();
        return visibility == null ? PsiModifier.PRIVATE : visibility;
    }

    @Override
    protected boolean areButtonsValid() {
        return getEnteredName() != null;
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        CheckBox forceReturn = myForceReturnCheckBox;
        myHelper.setForceReturn(forceReturn != null && forceReturn.getValueOrError());
        if (getEnteredName() == null) {
            return;
        }
        GrMethod method = ExtractUtil.createMethod(myHelper);
        if (method == null) {
            okAfterConflicts();
            return;
        }
        UIAccess uiAccess = UIAccess.current();
        validateMethod(method, myHelper).whenCompleteAsync((ok, error) -> {
            if (Boolean.TRUE.equals(ok)) {
                okAfterConflicts();
            }
        }, uiAccess);
    }

    @RequiredUIAccess
    private void okAfterConflicts() {
        GroovyApplicationSettings settings = GroovyApplicationSettings.getInstance();
        CheckBox specifyType = myCbSpecifyType;
        if (specifyType != null && specifyType.isEnabled()) {
            settings.EXTRACT_METHOD_SPECIFY_TYPE = specifyType.getValueOrError();
        }
        CheckBox forceReturn = myForceReturnCheckBox;
        if (forceReturn != null && forceReturn.isEnabled()) {
            settings.FORCE_RETURN = forceReturn.getValueOrError();
        }
        settings.EXTRACT_METHOD_VISIBILITY = getVisibility();
        myOK = true;
        closeOKAction();
    }

    protected ExtractMethodInfoHelper getHelper() {
        return myHelper;
    }

    @RequiredUIAccess
    private void update() {
        myHelper.setName(getEnteredName());
        updateSignature();
        validateButtons();
    }

    protected @Nullable String getEnteredName() {
        EditorBox nameField = myNameField;
        String text = nameField == null ? null : nameField.getValue();
        if (text != null && text.trim().length() > 0) {
            return text.trim();
        }
        return null;
    }

    @RequiredUIAccess
    private static CompletableFuture<Boolean> validateMethod(GrMethod method, ExtractMethodInfoHelper helper) {
        List<LocalizeValue> conflicts = new ArrayList<>();
        PsiClass owner = helper.getOwner();
        PsiMethod[] methods = ArrayUtil.mergeArrays(owner.getAllMethods(), new PsiMethod[]{method}, PsiMethod.ARRAY_FACTORY);
        Map<PsiMethod, List<PsiMethod>> map = DuplicatesUtil.factorDuplicates(methods, new HashingStrategy<>() {
            @Override
            public int hashCode(PsiMethod method) {
                return method.getSignature(PsiSubstitutor.EMPTY).hashCode();
            }

            @Override
            public boolean equals(PsiMethod method1, PsiMethod method2) {
                return method1.getSignature(PsiSubstitutor.EMPTY).equals(method2.getSignature(PsiSubstitutor.EMPTY));
            }
        });

        List<PsiMethod> list = map.get(method);
        if (list == null) {
            return CompletableFuture.completedFuture(Boolean.TRUE);
        }
        for (PsiMethod psiMethod : list) {
            if (psiMethod != method) {
                PsiClass containingClass = psiMethod.getContainingClass();
                if (containingClass == null) {
                    return CompletableFuture.completedFuture(Boolean.TRUE);
                }
                LocalizeValue message = containingClass instanceof GroovyScriptClass
                    ? GroovyRefactoringLocalize.methodIsAlreadyDefinedInScript(
                        GroovyRefactoringUtil.getMethodSignature(method),
                        CommonRefactoringUtil.htmlEmphasize(containingClass.getQualifiedName())
                    )
                    : GroovyRefactoringLocalize.methodIsAlreadyDefinedInClass(
                        GroovyRefactoringUtil.getMethodSignature(method),
                        CommonRefactoringUtil.htmlEmphasize(containingClass.getQualifiedName())
                    );
                conflicts.add(message);
            }
        }

        if (conflicts.isEmpty()) {
            return CompletableFuture.completedFuture(Boolean.TRUE);
        }
        return new ConflictsDialogDescriptor(helper.getProject(), conflicts).showAsync();
    }

    /*
     * Update signature text area
     */
    @RequiredUIAccess
    public void updateSignature() {
        EditorBox signature = mySignature;
        if (signature == null) {
            return;
        }
        StringBuilder buffer = new StringBuilder();
        String modifier = ExtractUtil.getModifierString(myHelper);
        buffer.append(modifier);
        buffer.append(ExtractUtil.getTypeString(myHelper, true, modifier));

        String enteredName = getEnteredName();
        ExtractUtil.appendName(buffer, enteredName == null ? "" : enteredName);

        buffer.append("(");
        String[] params = ExtractUtil.getParameterString(myHelper, false);
        if (params.length > 0) {
            String indent = "    ";
            buffer.append("\n");
            for (String param : params) {
                buffer.append(indent).append(param).append("\n");
            }
        }
        buffer.append(")");
        signature.setValue(buffer.toString());
    }

    public ExtractMethodSettings getSettings() {
        return new MyExtractMethodSettings(this);
    }

    private static class MyExtractMethodSettings implements ExtractMethodSettings {
        ExtractMethodInfoHelper myHelper;
        String myEnteredName;

        public MyExtractMethodSettings(GroovyExtractMethodDialog dialog) {
            myHelper = dialog.getHelper();
            myEnteredName = dialog.getEnteredName();
        }

        @Override
        public ExtractMethodInfoHelper getHelper() {
            return myHelper;
        }

        @Override
        public String getEnteredName() {
            return myEnteredName;
        }
    }
}
