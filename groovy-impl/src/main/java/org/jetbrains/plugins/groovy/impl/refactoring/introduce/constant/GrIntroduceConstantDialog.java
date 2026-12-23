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
package org.jetbrains.plugins.groovy.impl.refactoring.introduce.constant;

import com.intellij.java.impl.codeInsight.PackageUtil;
import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.impl.refactoring.ui.JavaVisibilityPanel;
import com.intellij.java.impl.refactoring.ui.UnifiedReferenceEditorCombo;
import com.intellij.java.language.impl.psi.impl.source.resolve.JavaResolveUtil;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.WriteAction;
import consulo.configurable.ConfigurationException;
import consulo.disposer.Disposable;
import consulo.groovy.impl.localize.GroovyRefactoringLocalize;
import consulo.ide.util.DirectoryChooserUtil;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.NameSuggestionsBox;
import consulo.language.editor.refactoring.ui.RefactoringDialogDescriptor;
import consulo.language.editor.ui.EditorBox;
import consulo.language.editor.ui.EditorComboBox;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiPackage;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;
import consulo.module.Module;
import consulo.project.Project;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Label;
import consulo.ui.MessageBoxes;
import consulo.ui.Space;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.RecentsManager;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.FormBuilder;
import consulo.util.lang.Comparing;
import consulo.util.lang.StringUtil;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.impl.actions.GroovyTemplates;
import org.jetbrains.plugins.groovy.impl.actions.GroovyTemplatesFactory;
import org.jetbrains.plugins.groovy.impl.actions.NewGroovyActionBase;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceContext;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceDialog;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.field.GrFieldNameSuggester;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.variable.GroovyVariableValidator;
import org.jetbrains.plugins.groovy.impl.refactoring.ui.GrTypeComboBox;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFile;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.impl.GroovyNamesUtil;
import org.jetbrains.plugins.groovy.refactoring.introduce.StringPartInfo;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * @author Maxim.Medvedev
 */
public class GrIntroduceConstantDialog extends RefactoringDialogDescriptor
    implements GrIntroduceConstantSettings, GrIntroduceDialog<GrIntroduceConstantSettings> {
    private static final Logger LOG = Logger.getInstance(GrIntroduceConstantDialog.class);
    private static final String RECENTS_KEY = "GrIntroduceConstantDialog.RECENTS_KEY";

    private final GrIntroduceContext myContext;
    private @Nullable PsiClass myTargetClass;
    private final @Nullable PsiClass myDefaultTargetClass;

    private @Nullable GrTypeComboBox myTypeCombo;
    private @Nullable EditorBox myNameField;
    private @Nullable EditorComboBox myTargetClassEditor;
    private @Nullable JavaVisibilityPanel myJavaVisibilityPanel;
    private @Nullable CheckBox myReplaceAllOccurrences;
    private @Nullable TargetClassInfo myTargetClassInfo;
    private boolean myOK;

    public GrIntroduceConstantDialog(GrIntroduceContext context, @Nullable PsiClass defaultTargetClass) {
        super(context.getProject(), GrIntroduceConstantHandler.REFACTORING_NAME);
        myContext = context;
        myTargetClass = defaultTargetClass;
        myDefaultTargetClass = defaultTargetClass;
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
        return HelpID.INTRODUCE_CONSTANT;
    }

    @Override
    public @Nullable String getDimensionServiceKey() {
        return "#org.jetbrains.plugins.groovy.refactoring.introduce.constant.GrIntroduceConstantDialog";
    }

    public static @Nullable PsiClass getParentClass(PsiElement occurrence) {
        PsiElement cur = occurrence;
        while (true) {
            PsiClass parentClass = PsiTreeUtil.getParentOfType(cur, PsiClass.class, true);
            if (parentClass == null || parentClass.isStatic()) {
                return parentClass;
            }
            cur = parentClass;
        }
    }

    @Override
    @RequiredUIAccess
    public @Nullable Component getPreferredFocusedComponent() {
        return myNameField;
    }

    @Override
    @RequiredUIAccess
    @RequiredReadAction
    protected Component createContentComponent(Disposable uiDisposable) {
        GrVariable var = myContext.getVar();
        GrExpression expression = myContext.getExpression();
        StringPartInfo stringPart = myContext.getStringPart();

        GrTypeComboBox typeCombo;
        if (expression != null) {
            typeCombo = GrTypeComboBox.createTypeComboBoxFromExpression(expression);
        }
        else if (stringPart != null) {
            typeCombo = GrTypeComboBox.createTypeComboBoxFromExpression(stringPart.getLiteral());
        }
        else {
            assert var != null;
            typeCombo = GrTypeComboBox.createTypeComboBoxWithDefType(var.getDeclaredType(), var);
        }
        myTypeCombo = typeCombo;

        List<String> names = new ArrayList<>();
        if (var != null) {
            names.add(var.getName());
        }
        if (expression != null) {
            names.addAll(suggestNames());
        }
        EditorBox nameField = NameSuggestionsBox.create(myProject, names.toArray(String[]::new), GroovyFileType.INSTANCE);
        nameField.addValueListener(event -> validateButtons());
        myNameField = nameField;
        GrTypeComboBox.registerUpDownHint(nameField, typeCombo);

        EditorComboBox targetClassEditor = UnifiedReferenceEditorCombo.create("", myProject, true, RECENTS_KEY);
        Set<String> possibleClassNames = new LinkedHashSet<>();
        if (myDefaultTargetClass != null && myDefaultTargetClass.getQualifiedName() != null) {
            possibleClassNames.add(myDefaultTargetClass.getQualifiedName());
        }
        List<String> occurrenceClassNames = new ArrayList<>();
        for (PsiElement occurrence : myContext.getOccurrences()) {
            PsiClass parentClass = getParentClass(occurrence);
            if (parentClass != null && parentClass.getQualifiedName() != null) {
                occurrenceClassNames.add(parentClass.getQualifiedName());
            }
        }
        // the occurrence classes are prepended one by one, so the last one comes first
        Collections.reverse(occurrenceClassNames);
        possibleClassNames.addAll(occurrenceClassNames);
        List<String> items = new ArrayList<>(possibleClassNames);
        for (String recent : targetClassEditor.getItems()) {
            if (!items.contains(recent)) {
                items.add(recent);
            }
        }
        targetClassEditor.setItems(items);
        if (!possibleClassNames.isEmpty()) {
            targetClassEditor.setValue(items.get(0));
        }
        targetClassEditor.addValueListener(event -> {
            targetClassChanged();
            validateButtons();
        });
        myTargetClassEditor = targetClassEditor;

        JavaVisibilityPanel visibilityPanel = new JavaVisibilityPanel(false, true);
        visibilityPanel.setVisibility(JavaRefactoringSettings.getInstance().INTRODUCE_CONSTANT_VISIBILITY);
        myJavaVisibilityPanel = visibilityPanel;

        CheckBox replaceAll = CheckBox.create(GroovyRefactoringLocalize.replaceAllOccurrences());
        myReplaceAllOccurrences = replaceAll;
        if (var != null) {
            replaceAll.setEnabled(false);
            replaceAll.setValue(true);
        }
        else if (myContext.getOccurrences().length < 2) {
            replaceAll.setVisible(false);
        }

        updateVisibilityPanel();

        VerticalLayout layout = VerticalLayout.create(Space.SMALL);
        layout.add(FormBuilder.create()
            .addLabeled(RefactoringLocalize.columnNameType(), typeCombo.getComponent())
            .addLabeled(GroovyRefactoringLocalize.nameLabel(), nameField)
            .build());
        Label targetClassLabel = Label.create(RefactoringLocalize.introduceConstantIntroduceToClass());
        targetClassLabel.setTarget(targetClassEditor);
        layout.add(targetClassLabel);
        layout.add(targetClassEditor);
        layout.add(replaceAll);
        layout.add(visibilityPanel.getComponent());
        return layout;
    }

    @Override
    public String getVisibilityModifier() {
        JavaVisibilityPanel visibilityPanel = myJavaVisibilityPanel;
        String visibility = visibilityPanel == null ? null : visibilityPanel.getVisibility();
        return visibility == null ? PsiModifier.PUBLIC : visibility;
    }

    @Override
    @RequiredReadAction
    public @Nullable PsiClass getTargetClass() {
        TargetClassInfo targetClassInfo = myTargetClassInfo;
        return targetClassInfo == null ? null : targetClassInfo.getTargetClass();
    }

    public String getTargetClassName() {
        EditorComboBox targetClassEditor = myTargetClassEditor;
        String text = targetClassEditor == null ? null : targetClassEditor.getValue();
        return text == null ? "" : text.trim();
    }

    @Override
    public GrIntroduceConstantSettings getSettings() {
        return this;
    }

    @Override
    public LinkedHashSet<String> suggestNames() {
        return new GrFieldNameSuggester(myContext, new GroovyVariableValidator(myContext), true).suggestNames();
    }

    @Override
    public String getName() {
        EditorBox nameField = myNameField;
        String name = nameField == null ? null : nameField.getValue();
        return name == null ? "" : name;
    }

    @Override
    public boolean replaceAllOccurrences() {
        CheckBox replaceAll = myReplaceAllOccurrences;
        return replaceAll != null && replaceAll.getValueOrError();
    }

    @Override
    public @Nullable PsiType getSelectedType() {
        GrTypeComboBox typeCombo = myTypeCombo;
        return typeCombo == null ? null : typeCombo.getSelectedType();
    }

    @RequiredUIAccess
    private void targetClassChanged() {
        myTargetClass = JavaPsiFacade.getInstance(myProject).findClass(getTargetClassName(), GlobalSearchScope.projectScope(myProject));
        updateVisibilityPanel();
    }

    @RequiredUIAccess
    private void updateVisibilityPanel() {
        JavaVisibilityPanel visibilityPanel = myJavaVisibilityPanel;
        if (visibilityPanel == null) {
            return;
        }
        PsiClass targetClass = myTargetClass;
        if (targetClass != null && targetClass.isInterface()) {
            visibilityPanel.disableAllButPublic();
            return;
        }
        visibilityPanel.enableAll();
        // exclude all modifiers not visible from all occurrences
        Set<String> visible = new HashSet<>();
        visible.add(PsiModifier.PRIVATE);
        visible.add(PsiModifier.PROTECTED);
        visible.add(PsiModifier.PACKAGE_LOCAL);
        visible.add(PsiModifier.PUBLIC);
        for (PsiElement occurrence : myContext.getOccurrences()) {
            for (Iterator<String> iterator = visible.iterator(); iterator.hasNext(); ) {
                String modifier = iterator.next();
                try {
                    String modifierText = PsiModifier.PACKAGE_LOCAL.equals(modifier) ? "" : modifier + " ";
                    PsiField field = JavaPsiFacade.getInstance(myProject)
                        .getElementFactory()
                        .createFieldFromText(modifierText + "int xxx;", targetClass);
                    if (!JavaResolveUtil.isAccessible(field, targetClass, field.getModifierList(), occurrence, targetClass, null)) {
                        iterator.remove();
                    }
                }
                catch (IncorrectOperationException e) {
                    LOG.error(e);
                }
            }
        }
        if (!visible.contains(getVisibilityModifier())) {
            if (visible.contains(PsiModifier.PUBLIC)) {
                visibilityPanel.setVisibility(PsiModifier.PUBLIC);
            }
            if (visible.contains(PsiModifier.PACKAGE_LOCAL)) {
                visibilityPanel.setVisibility(PsiModifier.PACKAGE_LOCAL);
            }
            if (visible.contains(PsiModifier.PROTECTED)) {
                visibilityPanel.setVisibility(PsiModifier.PROTECTED);
            }
            if (visible.contains(PsiModifier.PRIVATE)) {
                visibilityPanel.setVisibility(PsiModifier.PRIVATE);
            }
        }
    }

    @Override
    protected void canRun() throws ConfigurationException {
        String text = getName();
        if (!GroovyNamesUtil.isIdentifier(text)) {
            throw new ConfigurationException(GroovyRefactoringLocalize.nameIsWrong(text));
        }

        String targetClassName = getTargetClassName();
        if (targetClassName.isEmpty()) {
            throw new ConfigurationException(GroovyRefactoringLocalize.targetClassIsNotSpecified());
        }
        if (!JavaPsiFacade.getInstance(myProject).getNameHelper().isQualifiedName(targetClassName)) {
            throw new ConfigurationException(GroovyRefactoringLocalize.isNotClassName(targetClassName));
        }
    }

    @Override
    @RequiredUIAccess
    protected void doAction() {
        String targetClassName = getTargetClassName();

        if (myDefaultTargetClass == null
            || !targetClassName.isEmpty() && !Comparing.strEqual(targetClassName, myDefaultTargetClass.getQualifiedName())) {
            Module module = myContext.getPlace().getModule();
            PsiClass newClass = JavaPsiFacade.getInstance(myProject).findClass(targetClassName, GlobalSearchScope.projectScope(myProject));
            TargetClassInfo targetClassInfo = new TargetClassInfo(
                targetClassName,
                myContext.getPlace().getContainingFile().getContainingDirectory(),
                module,
                myProject
            );
            if (newClass != null) {
                finishOKUnlessFieldExists(newClass, targetClassInfo, targetClassName);
                return;
            }
            UIAccess uiAccess = UIAccess.current();
            MessageBoxes.okCancel()
                .asError()
                .title(RefactoringLocalize.introduceConstantTitle())
                .text(GroovyRefactoringLocalize.classDoesNotExistInTheModule())
                .showAsync(myProject)
                .whenCompleteAsync((ok, error) -> {
                    if (Boolean.TRUE.equals(ok)) {
                        targetClassInfo.chooseDirectoryAsync()
                            .whenCompleteAsync((directory, chooseError) -> finishOK(targetClassInfo, targetClassName), uiAccess);
                    }
                }, uiAccess);
            return;
        }
        finishOKUnlessFieldExists(myDefaultTargetClass, new TargetClassInfo(myDefaultTargetClass), targetClassName);
    }

    /**
     * A class which exists may already have a field of the name of the constant: the user is asked here, before the refactoring
     * takes the write lock.
     */
    @RequiredUIAccess
    private void finishOKUnlessFieldExists(PsiClass targetClass, TargetClassInfo targetClassInfo, String targetClassName) {
        String name = getName();
        PsiField oldField = name == null ? null : targetClass.findFieldByName(name, true);
        if (oldField == null) {
            finishOK(targetClassInfo, targetClassName);
            return;
        }
        PsiClass fieldClass = oldField.getContainingClass();
        MessageBoxes.yesNo()
            .asWarning()
            .title(GrIntroduceConstantHandler.REFACTORING_NAME)
            .text(RefactoringLocalize.fieldExists(name, fieldClass == null ? "" : fieldClass.getQualifiedName()))
            .showAsync(myProject)
            .thenAcceptAsync(yes -> {
                if (Boolean.TRUE.equals(yes)) {
                    finishOK(targetClassInfo, targetClassName);
                }
            }, UIAccess.current())
            .whenComplete((result, error) -> {
                if (error != null) {
                    LOG.error(error);
                }
            });
    }

    @RequiredUIAccess
    private void finishOK(TargetClassInfo targetClassInfo, String targetClassName) {
        myTargetClassInfo = targetClassInfo;
        JavaRefactoringSettings.getInstance().INTRODUCE_CONSTANT_VISIBILITY = getVisibilityModifier();
        RecentsManager.getInstance(myProject).registerRecentEntry(RECENTS_KEY, targetClassName);
        myOK = true;
        closeOKAction();
    }

    private static class TargetClassInfo {
        private PsiClass myTargetClass;
        private @Nullable PsiDirectory myChosenDirectory;

        String myQualifiedName;
        PsiDirectory myBaseDirectory;
        Module myModule;
        Project myProject;

        private TargetClassInfo(PsiClass targetClass) {
            myTargetClass = targetClass;
        }

        private TargetClassInfo(String qualifiedName, PsiDirectory baseDirectory, Module module, Project project) {
            myQualifiedName = qualifiedName;
            myBaseDirectory = baseDirectory;
            myModule = module;
            myProject = project;
        }

        /**
         * Asks the user for the directory of the class still to be created when its package spans several directories.
         * Without an answer the class is not created.
         */
        @RequiredUIAccess
        public CompletableFuture<@Nullable PsiDirectory> chooseDirectoryAsync() {
            if (myTargetClass != null) {
                return CompletableFuture.completedFuture(null);
            }
            GlobalSearchScope scope = GlobalSearchScope.projectScope(myProject);
            if (JavaPsiFacade.getInstance(myProject).findClass(myQualifiedName, scope) != null) {
                return CompletableFuture.completedFuture(null);
            }
            PsiPackage psiPackage = JavaPsiFacade.getInstance(myProject).findPackage(StringUtil.getPackageName(myQualifiedName));
            if (psiPackage == null) {
                return CompletableFuture.completedFuture(null);
            }
            PsiDirectory[] directories = psiPackage.getDirectories(GlobalSearchScope.allScope(myProject));
            if (directories.length <= 1) {
                return CompletableFuture.completedFuture(null);
            }
            return DirectoryChooserUtil.chooseDirectoryAsync(directories, null, myProject, new HashMap<>())
                .thenApply(directory -> {
                    myChosenDirectory = directory;
                    return directory;
                });
        }

        @RequiredReadAction
        public @Nullable PsiClass getTargetClass() {
            if (myTargetClass == null) {
                myTargetClass = getTargetClass(myQualifiedName, myBaseDirectory, myProject, myModule, myChosenDirectory);
            }
            return myTargetClass;
        }

        /**
         * @param chosenDirectory the directory {@link #chooseDirectoryAsync()} asked for, when the package spans several
         */
        @RequiredReadAction
        private static @Nullable PsiClass getTargetClass(
            String qualifiedName,
            PsiDirectory baseDirectory,
            Project project,
            Module module,
            @Nullable PsiDirectory chosenDirectory
        ) {
            GlobalSearchScope scope = GlobalSearchScope.projectScope(project);

            PsiClass targetClass = JavaPsiFacade.getInstance(project).findClass(qualifiedName, scope);
            if (targetClass != null) {
                return targetClass;
            }

            String packageName = StringUtil.getPackageName(qualifiedName);
            PsiPackage psiPackage = JavaPsiFacade.getInstance(project).findPackage(packageName);
            PsiDirectory psiDirectory;
            if (psiPackage != null) {
                PsiDirectory[] directories = psiPackage.getDirectories(GlobalSearchScope.allScope(project));
                psiDirectory = directories.length > 1 ? chosenDirectory : directories[0];
            }
            else {
                psiDirectory = PackageUtil.findOrCreateDirectoryForPackage(module, packageName, baseDirectory, false);
            }
            if (psiDirectory == null) {
                return null;
            }
            String shortName = StringUtil.getShortName(qualifiedName);
            String fileName = shortName + NewGroovyActionBase.GROOVY_EXTENSION;

            return WriteAction.compute(() -> {
                GroovyFile file =
                    (GroovyFile)GroovyTemplatesFactory.createFromTemplate(psiDirectory, shortName, fileName, GroovyTemplates.GROOVY_CLASS, true);
                return file.getTypeDefinitions()[0];
            });
        }
    }
}
