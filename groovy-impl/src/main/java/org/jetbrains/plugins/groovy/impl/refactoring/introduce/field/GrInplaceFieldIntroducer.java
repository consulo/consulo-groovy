// Copyright 2000-2024 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
/*
 * Copyright 2013-2026 consulo.io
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

import com.intellij.java.impl.refactoring.introduceField.IntroduceFieldHandler;
import com.intellij.java.language.codeInsight.TestFrameworks;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiField;
import com.intellij.java.language.psi.PsiModifier;
import com.intellij.java.language.psi.PsiType;
import consulo.annotation.access.RequiredReadAction;
import consulo.groovy.impl.localize.GroovyRefactoringLocalize;
import consulo.language.editor.refactoring.introduce.inplace.KeyboardComboSwitcher;
import consulo.language.editor.refactoring.introduce.inplace.OccurrencesChooser;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import consulo.ui.util.LabeledBuilder;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.SmartList;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyNameSuggestionUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrAbstractInplaceIntroducer;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrFinalListener;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceContext;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceHandlerBase;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFile;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFileBase;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrTypeDefinition;
import org.jetbrains.plugins.groovy.lang.psi.impl.synthetic.GroovyScriptClass;
import org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil;
import org.jetbrains.plugins.groovy.refactoring.introduce.StringPartInfo;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;

/**
 * @author Max Medvedev
 */
public class GrInplaceFieldIntroducer extends GrAbstractInplaceIntroducer<GrIntroduceFieldSettings> {
    private final EnumSet<GrIntroduceFieldSettings.Init> myApplicablePlaces;
    private @Nullable GrInplaceIntroduceFieldPanel myPanel;
    private final GrFinalListener finalListener;
    private final String[] mySuggestedNames;
    private boolean myIsStatic;
    private final @Nullable GrVariable myLocalVar;

    @RequiredUIAccess
    @RequiredReadAction
    public GrInplaceFieldIntroducer(GrIntroduceContext context, OccurrencesChooser.ReplaceChoice choice) {
        super(IntroduceFieldHandler.REFACTORING_NAME.get(), choice, context);

        finalListener = new GrFinalListener(myEditor);

        myLocalVar = GrIntroduceHandlerBase.resolveLocalVar(context);
        if (myLocalVar != null) {
            //myLocalVariable = myLocalVar;
            List<String> result = new SmartList<>(myLocalVar.getName());

            GrExpression initializer = myLocalVar.getInitializerGroovy();
            if (initializer != null) {
                ContainerUtil.addAll(
                    result,
                    GroovyNameSuggestionUtil.suggestVariableNames(initializer, new GroovyInplaceFieldValidator(getContext()), false)
                );
            }
            mySuggestedNames = ArrayUtil.toStringArray(result);
        }
        else {
            mySuggestedNames = GroovyNameSuggestionUtil.suggestVariableNames(
                context.getExpression(),
                new GroovyInplaceFieldValidator(getContext()),
                false
            );
        }
        myApplicablePlaces = getApplicableInitPlaces();
    }

    @Override
    @RequiredReadAction
    protected @Nullable PsiElement checkLocalScope() {
        GrVariable variable = getVariable();
        if (variable instanceof PsiField field) {
            return field.getContainingClass();
        }
        else {
            PsiFile file = variable.getContainingFile();
            if (file instanceof GroovyFile groovyFile) {
                return groovyFile.getScriptClass();
            }
            else {
                return null;
            }
        }
    }

    @Override
    protected @Nullable GrVariable runRefactoring(GrIntroduceContext context, GrIntroduceFieldSettings settings, boolean processUsages) {
        return refactorInWriteAction(() -> {
            GrIntroduceFieldProcessor processor = new GrIntroduceFieldProcessor(context, settings);
            return processUsages ? processor.run()
                : processor.insertField((PsiClass) context.getScope()).getVariables()[0];
        });
    }

    @Override
    protected @Nullable GrIntroduceFieldSettings getInitialSettingsForInplace(GrIntroduceContext context,
                                                                              OccurrencesChooser.ReplaceChoice choice,
                                                                              String[] names) {
        return new GrIntroduceFieldSettings() {
            @Override
            public boolean declareFinal() {
                return false;
            }

            @Override
            public Init initializeIn() {
                return Init.FIELD_DECLARATION;
            }

            @Override
            public String getVisibilityModifier() {
                return PsiModifier.PRIVATE;
            }

            @Override
            public boolean isStatic() {
                boolean hasInstanceInScope = true;
                PsiClass clazz = (PsiClass) context.getScope();
                if (replaceAllOccurrences()) {
                    for (PsiElement occurrence : context.getOccurrences()) {
                        if (!PsiUtil.hasEnclosingInstanceInScope(clazz, occurrence, false)) {
                            hasInstanceInScope = false;
                            break;
                        }
                    }
                }
                else if (context.getExpression() != null) {
                    hasInstanceInScope = PsiUtil.hasEnclosingInstanceInScope(clazz, context.getExpression(), false);
                }
                else if (context.getStringPart() != null) {
                    hasInstanceInScope = PsiUtil.hasEnclosingInstanceInScope(clazz, context.getStringPart().getLiteral(), false);
                }

                return !hasInstanceInScope;
            }

            @Override
            public boolean removeLocalVar() {
                return myLocalVar != null;
            }

            @Override
            public @Nullable String getName() {
                return names[0];
            }

            @Override
            public boolean replaceAllOccurrences() {
                return context.getVar() != null || choice == OccurrencesChooser.ReplaceChoice.ALL;
            }

            @Override
            public @Nullable PsiType getSelectedType() {
                GrExpression expression = context.getExpression();
                GrVariable var = context.getVar();
                StringPartInfo stringPart = context.getStringPart();
                return var != null ? var.getDeclaredType() :
                    expression != null ? expression.getType() :
                    stringPart != null ? stringPart.getLiteral().getType() :
                    null;
            }
        };
    }

    @Override
    protected GrIntroduceFieldSettings getSettings() {
        return new GrIntroduceFieldSettings() {
            @Override
            public boolean declareFinal() {
                return myPanel != null && myPanel.isFinal();
            }

            @Override
            public Init initializeIn() {
                return myPanel != null ? myPanel.getInitPlace() : Init.FIELD_DECLARATION;
            }

            @Override
            public String getVisibilityModifier() {
                return PsiModifier.PRIVATE;
            }

            @Override
            public boolean isStatic() {
                return myIsStatic;
            }

            @Override
            public boolean removeLocalVar() {
                return myLocalVar != null;
            }

            @Override
            public @Nullable String getName() {
                return getInputName();
            }

            @Override
            public boolean replaceAllOccurrences() {
                return isReplaceAllOccurrences();
            }

            @Override
            public @Nullable PsiType getSelectedType() {
                return GrInplaceFieldIntroducer.this.getSelectedType();
            }
        };
    }

    @Override
    protected String getActionName() {
        return IntroduceFieldHandler.REFACTORING_NAME.get();
    }

    @Override
    protected String[] suggestNames(boolean replaceAll, @Nullable GrVariable variable) {
        return mySuggestedNames;
    }

    @Override
    protected void saveSettings(GrVariable variable) {

    }

    @Override
    @RequiredUIAccess
    protected void restoreState(GrVariable psiField) {
        myIsStatic = psiField.hasModifierProperty(PsiModifier.STATIC);

        super.restoreState(psiField);
    }

    @Override
    @RequiredUIAccess
    protected @Nullable Component getComponent() {
        GrInplaceIntroduceFieldPanel panel = new GrInplaceIntroduceFieldPanel();
        myPanel = panel;
        return panel.getRootPane();
    }

    @RequiredReadAction
    private EnumSet<GrIntroduceFieldSettings.Init> getApplicableInitPlaces() {
        return getApplicableInitPlaces(getContext(), isReplaceAllOccurrences());
    }

    @RequiredReadAction
    public static EnumSet<GrIntroduceFieldSettings.Init> getApplicableInitPlaces(GrIntroduceContext context,
                                                                                 boolean replaceAllOccurrences) {
        EnumSet<GrIntroduceFieldSettings.Init> result = EnumSet.noneOf(GrIntroduceFieldSettings.Init.class);

        if (!(context.getScope() instanceof GroovyScriptClass || context.getScope() instanceof GroovyFileBase)) {
            if (context.getExpression() != null ||
                context.getVar() != null && context.getVar().getInitializerGroovy() != null ||
                context.getStringPart() != null) {
                result.add(GrIntroduceFieldSettings.Init.FIELD_DECLARATION);
            }
            result.add(GrIntroduceFieldSettings.Init.CONSTRUCTOR);
        }

        PsiElement scope = context.getScope();
        if (scope instanceof GroovyScriptClass) {
            scope = scope.getContainingFile();
        }

        if (replaceAllOccurrences || context.getExpression() != null) {
            PsiElement[] occurrences = replaceAllOccurrences ? context.getOccurrences() : new PsiElement[]{context.getExpression()};
            PsiElement parent = PsiTreeUtil.findCommonParent(occurrences);
            PsiElement container = GrIntroduceHandlerBase.getEnclosingContainer(parent);
            if (container != null && PsiTreeUtil.isAncestor(scope, container, false)) {
                PsiElement anchor = GrIntroduceHandlerBase.findAnchor(occurrences, container);
                if (anchor != null) {
                    result.add(GrIntroduceFieldSettings.Init.CUR_METHOD);
                }
            }
        }

        if (scope instanceof GrTypeDefinition && TestFrameworks.getInstance().isTestClass((PsiClass) scope)) {
            result.add(GrIntroduceFieldSettings.Init.SETUP_METHOD);
        }

        return result;
    }

    public class GrInplaceIntroduceFieldPanel {
        private final VerticalLayout myRootPane;
        private final ComboBox<GrIntroduceFieldSettings.Init> myInitCB;
        private final CheckBox myDeclareFinalCB;
        private final Component myPreview;

        @RequiredUIAccess
        public GrInplaceIntroduceFieldPanel() {
            myPreview = getPreviewComponent();

            myInitCB = ComboBox.create(myApplicablePlaces);
            myInitCB.setTextRenderer(place -> place != null ? LocalizeValue.localizeTODO(place.toString()) : LocalizeValue.empty());
            if (!myApplicablePlaces.isEmpty()) {
                myInitCB.setValue(myApplicablePlaces.iterator().next(), false);
            }

            myDeclareFinalCB = CheckBox.create(RefactoringLocalize.declareFinal(), false);
            myDeclareFinalCB.setFocusable(false);

            myRootPane = VerticalLayout.create();
            myRootPane.add(myPreview);
            myRootPane.add(LabeledBuilder.filled(GroovyRefactoringLocalize.initializeInLabel(), myInitCB));
            myRootPane.add(myDeclareFinalCB);

            KeyboardComboSwitcher.setupActions(myInitCB, myProject);

            myDeclareFinalCB.addValueListener(event -> CommandProcessor.getInstance().newCommand()
                .project(myProject)
                .name(LocalizeValue.ofNullable(getCommandName()))
                .groupId(getCommandName())
                .inWriteAction()
                .run(() -> {
                    PsiDocumentManager.getInstance(myProject).commitDocument(myEditor.getDocument());
                    GrVariable variable = getVariable();
                    if (variable != null) {
                        finalListener.perform(myDeclareFinalCB.getValue(), variable);
                    }
                }));
        }

        public Component getRootPane() {
            return myRootPane;
        }

        public GrIntroduceFieldSettings.@Nullable Init getInitPlace() {
            return myInitCB.getValue();
        }

        public boolean isFinal() {
            return myDeclareFinalCB.getValue();
        }
    }
}
