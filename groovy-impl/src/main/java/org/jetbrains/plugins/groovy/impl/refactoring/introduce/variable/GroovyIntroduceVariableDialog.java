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

package org.jetbrains.plugins.groovy.impl.refactoring.introduce.variable;

import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.language.psi.PsiType;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.groovy.impl.localize.GroovyRefactoringLocalize;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.NameSuggestionsBox;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorBox;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.HorizontalLayout;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceContext;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceDialog;
import org.jetbrains.plugins.groovy.impl.refactoring.ui.GrTypeComboBox;
import org.jetbrains.plugins.groovy.impl.settings.GroovyApplicationSettings;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.impl.GroovyNamesUtil;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.concurrent.CompletableFuture;

public class GroovyIntroduceVariableDialog extends RefactoringDialogDescriptor implements GrIntroduceDialog<GroovyIntroduceVariableSettings> {
    private final GrExpression myExpression;
    private final int myOccurrencesCount;
    private final GrIntroduceVariableHandler.Validator myValidator;
    private final GrIntroduceContext myContext;

    private @Nullable EditorBox myNameField;
    private @Nullable CheckBox myCbIsFinal;
    private @Nullable CheckBox myCbReplaceAllOccurrences;
    private @Nullable GrTypeComboBox myTypeComboBox;
    private boolean myOK;

    public GroovyIntroduceVariableDialog(GrIntroduceContext context, GrIntroduceVariableHandler.Validator validator) {
        super(context.getProject(), GroovyRefactoringLocalize.introduceVariableTitle());
        myContext = context;
        myExpression = context.getStringPart() != null ? context.getStringPart().getLiteral() : context.getExpression();
        myOccurrencesCount = context.getOccurrences().length;
        myValidator = validator;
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
        return HelpID.INTRODUCE_VARIABLE;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#org.jetbrains.plugins.groovy.refactoring.introduce.variable.GroovyIntroduceVariableDialog";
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

        GrTypeComboBox typeComboBox = GrTypeComboBox.createTypeComboBoxFromExpression(myExpression, settings.INTRODUCE_LOCAL_SELECT_DEF);
        myTypeComboBox = typeComboBox;

        LinkedHashSet<String> names = suggestNames();
        EditorBox nameField = NameSuggestionsBox.create(myProject, names.toArray(String[]::new), GroovyFileType.GROOVY_FILE_TYPE);
        nameField.addValueListener(event -> validateButtons());
        myNameField = nameField;
        GrTypeComboBox.registerUpDownHint(nameField, typeComboBox);

        CheckBox isFinal = CheckBox.create(RefactoringLocalize.declareFinal(), settings.INTRODUCE_LOCAL_CREATE_FINALS);
        myCbIsFinal = isFinal;

        CheckBox replaceAll = CheckBox.create(
            myOccurrencesCount > 1
                ? RefactoringLocalize.replaceAllOccurences(myOccurrencesCount)
                : GroovyRefactoringLocalize.replaceAllOccurrences()
        );
        replaceAll.setEnabled(myOccurrencesCount > 1);
        myCbReplaceAllOccurrences = replaceAll;

        HorizontalLayout options = HorizontalLayout.create();
        options.add(isFinal);
        options.add(replaceAll);

        VerticalLayout layout = VerticalLayout.create();
        layout.add(FormBuilder.create()
            .addLabeled(RefactoringLocalize.columnNameType(), typeComboBox.getComponent())
            .addLabeled(GroovyRefactoringLocalize.nameLabel(), nameField)
            .build());
        layout.add(options);
        return layout;
    }

    @Override
    protected void canRun() throws ConfigurationException {
        String text = getEnteredName();
        if (!GroovyNamesUtil.isIdentifier(text)) {
            throw new ConfigurationException(GroovyRefactoringLocalize.nameIsWrong(text));
        }
    }

    protected String getEnteredName() {
        EditorBox nameField = myNameField;
        String name = nameField == null ? null : nameField.getValue();
        return name == null ? "" : name;
    }

    protected boolean isReplaceAllOccurrences() {
        CheckBox replaceAll = myCbReplaceAllOccurrences;
        return replaceAll != null && replaceAll.getValueOrError();
    }

    private boolean isDeclareFinal() {
        CheckBox isFinal = myCbIsFinal;
        return isFinal != null && isFinal.getValueOrError();
    }

    private @Nullable PsiType getSelectedType() {
        GrTypeComboBox typeComboBox = myTypeComboBox;
        return typeComboBox == null ? null : typeComboBox.getSelectedType();
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        UIAccess uiAccess = UIAccess.current();
        myValidator.isOKAsync(getSettings()).whenCompleteAsync((ok, error) -> {
            if (!Boolean.TRUE.equals(ok)) {
                return;
            }
            GroovyApplicationSettings settings = GroovyApplicationSettings.getInstance();
            CheckBox isFinal = myCbIsFinal;
            if (isFinal != null && isFinal.isEnabled()) {
                settings.INTRODUCE_LOCAL_CREATE_FINALS = isFinal.getValueOrError();
            }
            settings.INTRODUCE_LOCAL_SELECT_DEF = getSelectedType() == null;
            myOK = true;
            closeOKAction();
        }, uiAccess);
    }

    @Override
    public GroovyIntroduceVariableSettings getSettings() {
        return new MyGroovyIntroduceVariableSettings(this);
    }

    @Override
    public LinkedHashSet<String> suggestNames() {
        return new GrVariableNameSuggester(myContext, myValidator);
    }

    private static class MyGroovyIntroduceVariableSettings implements GroovyIntroduceVariableSettings {
        private final String myEnteredName;
        private final boolean myIsReplaceAllOccurrences;
        private final boolean myIsDeclareFinal;
        private final @Nullable PsiType mySelectedType;

        public MyGroovyIntroduceVariableSettings(GroovyIntroduceVariableDialog dialog) {
            myEnteredName = dialog.getEnteredName();
            myIsReplaceAllOccurrences = dialog.isReplaceAllOccurrences();
            myIsDeclareFinal = dialog.isDeclareFinal();
            mySelectedType = dialog.getSelectedType();
        }

        @Override
        public String getName() {
            return myEnteredName;
        }

        @Override
        public boolean replaceAllOccurrences() {
            return myIsReplaceAllOccurrences;
        }

        @Override
        public boolean isDeclareFinal() {
            return myIsDeclareFinal;
        }

        @Override
        public @Nullable PsiType getSelectedType() {
            return mySelectedType;
        }
    }
}
