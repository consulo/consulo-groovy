// Copyright 2000-2026 JetBrains s.r.o. and contributors. Use of this source code is governed by the Apache 2.0 license.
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
package org.jetbrains.plugins.groovy.impl.refactoring.introduce.variable;

import com.intellij.java.impl.refactoring.util.CanonicalTypes;
import com.intellij.java.language.psi.PsiType;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.language.editor.refactoring.introduce.inplace.OccurrencesChooser;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.template.TemplateBuilder;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.Space;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.action.Shortcut;
import consulo.ui.ex.keymap.util.KeymapUtil;
import consulo.ui.layout.VerticalLayout;
import consulo.undoRedo.CommandProcessor;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyNameSuggestionUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrAbstractInplaceIntroducer;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrFinalListener;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceContext;
import org.jetbrains.plugins.groovy.impl.settings.GroovyApplicationSettings;
import org.jetbrains.plugins.groovy.impl.template.expressions.ChooseTypeExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.auxiliary.modifiers.GrModifier;
import org.jetbrains.plugins.groovy.lang.psi.api.auxiliary.modifiers.GrModifierList;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrTypeElement;
import org.jetbrains.plugins.groovy.lang.psi.expectedTypes.SupertypeConstraint;
import org.jetbrains.plugins.groovy.lang.psi.expectedTypes.TypeConstraint;
import org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil;
import org.jetbrains.plugins.groovy.refactoring.introduce.StringPartInfo;
import org.jspecify.annotations.Nullable;

/**
 * @author Max Medvedev
 * @since 2013-10-29
 */
public abstract class GrInplaceVariableIntroducer extends GrAbstractInplaceIntroducer<GroovyIntroduceVariableSettings> {
    private @Nullable CheckBox myCanBeFinalCb;

    @RequiredUIAccess
    public GrInplaceVariableIntroducer(String title,
                                       OccurrencesChooser.ReplaceChoice replaceChoice,
                                       GrIntroduceContext context) {
        super(title, replaceChoice, context);
        setAdvertisementText(getAdvertisementText());
    }

    private static @Nullable String getAdvertisementText() {
        Shortcut shortcut = KeymapUtil.getPrimaryShortcut("PreviousTemplateVariable");
        if (shortcut != null) {
            return "Press " + KeymapUtil.getShortcutText(shortcut) + " to change type";
        }
        return null;
    }

    @Override
    protected String getActionName() {
        return GrIntroduceVariableHandler.REFACTORING_NAME.get();
    }

    @Override
    protected String[] suggestNames(boolean replaceAll, @Nullable GrVariable variable) {
        return GroovyNameSuggestionUtil.suggestVariableNames(getContext().getExpression(), new GroovyVariableValidator(getContext()));
    }

    @Override
    @RequiredUIAccess
    protected Component getComponent() {
        CheckBox canBeFinalCb = CheckBox.create(RefactoringLocalize.declareFinal(), false);
        canBeFinalCb.setFocusable(false);
        myCanBeFinalCb = canBeFinalCb;
        GrFinalListener finalListener = new GrFinalListener(myEditor);
        canBeFinalCb.addValueListener(event -> CommandProcessor.getInstance().newCommand()
            .project(myProject)
            .name(LocalizeValue.ofNullable(getCommandName()))
            .groupId(getCommandName())
            .inWriteAction()
            .run(() -> {
                PsiDocumentManager.getInstance(myProject).commitDocument(myEditor.getDocument());
                GrVariable variable = getVariable();
                if (variable != null) {
                    finalListener.perform(canBeFinalCb.getValue(), variable);
                }
            }));
        VerticalLayout panel = VerticalLayout.create();
        panel.add(canBeFinalCb);
        panel.paddingBuilder().allSet(Space.SMALL).apply();

        return panel;
    }

    @Override
    @RequiredReadAction
    protected @Nullable GroovyIntroduceVariableSettings getInitialSettingsForInplace(GrIntroduceContext context,
                                                                                     OccurrencesChooser.ReplaceChoice choice,
                                                                                     String[] names) {
        return new GroovyIntroduceVariableSettings() {
            private final CanonicalTypes.@Nullable Type myType;

            {
                GrExpression expression = context.getExpression();
                StringPartInfo stringPart = context.getStringPart();
                GrVariable var = context.getVar();
                PsiType type = expression != null ? expression.getType() :
                    var != null ? var.getType() :
                    stringPart != null ? stringPart.getLiteral().getType() :
                    null;
                myType = type != null && !PsiType.NULL.equals(type) ? CanonicalTypes.createTypeWrapper(type) : null;
            }

            @Override
            public boolean isDeclareFinal() {
                return myCanBeFinalCb != null ? myCanBeFinalCb.getValue() : false;
            }

            @Override
            public @Nullable String getName() {
                return names[0];
            }

            @Override
            public boolean replaceAllOccurrences() {
                return choice == OccurrencesChooser.ReplaceChoice.ALL;
            }

            @Override
            public @Nullable PsiType getSelectedType() {
                return myType != null ? myType.getType(context.getPlace(), context.getPlace().getManager()) : null;
            }
        };
    }

    @Override
    @RequiredWriteAction
    protected void addAdditionalVariables(TemplateBuilder builder) {
        GrVariable variable = getVariable();
        assert variable != null && variable.getInitializerGroovy() != null;
        PsiType initializerType = variable.getInitializerGroovy().getType();
        TypeConstraint[] constraints = initializerType != null && !initializerType.equals(PsiType.NULL)
            ? new SupertypeConstraint[]{SupertypeConstraint.create(initializerType)}
            : TypeConstraint.EMPTY_ARRAY;
        ChooseTypeExpression typeExpression = new ChooseTypeExpression(constraints, variable.getManager(), variable.getResolveScope(), true,
            GroovyApplicationSettings.getInstance().INTRODUCE_LOCAL_SELECT_DEF);
        PsiElement element = getTypeElementOrDef(variable);
        if (element == null) {
            return;
        }
        builder.replaceElement(element, "Variable_type", typeExpression, true, true);
    }

    private static @Nullable PsiElement getTypeElementOrDef(GrVariable variable) {
        GrTypeElement typeElement = variable.getTypeElementGroovy();
        if (typeElement != null) {
            return typeElement;
        }

        GrModifierList modifierList = variable.getModifierList();
        return modifierList != null ? PsiUtil.findModifierInList(modifierList, GrModifier.DEF) : null;
    }

    @Override
    protected GroovyIntroduceVariableSettings getSettings() {
        return new GroovyIntroduceVariableSettings() {
            @Override
            public boolean isDeclareFinal() {
                return myCanBeFinalCb != null && myCanBeFinalCb.getValue();
            }

            @Override
            public @Nullable String getName() {
                return GrInplaceVariableIntroducer.this.getInputName();
            }

            @Override
            public boolean replaceAllOccurrences() {
                return isReplaceAllOccurrences();
            }

            @Override
            public @Nullable PsiType getSelectedType() {
                return GrInplaceVariableIntroducer.this.getSelectedType();
            }
        };
    }

    @Override
    protected void saveSettings(GrVariable variable) {
        GroovyApplicationSettings.getInstance().INTRODUCE_LOCAL_SELECT_DEF = variable.getDeclaredType() == null;
    }

    @Override
    @RequiredReadAction
    protected int getCaretOffset() {
        return getVariable().getNameIdentifierGroovy().getTextRange().getEndOffset();
    }
}
