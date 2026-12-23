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
package org.jetbrains.plugins.groovy.impl.refactoring.introduce.constant;

import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiField;
import com.intellij.java.language.psi.PsiModifier;
import com.intellij.java.language.psi.PsiType;
import consulo.annotation.access.RequiredReadAction;
import consulo.language.editor.refactoring.introduce.inplace.OccurrencesChooser;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.ui.CheckBox;
import consulo.ui.Component;
import consulo.ui.UIAccess;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.VerticalLayout;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.SmartList;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyNameSuggestionUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrAbstractInplaceIntroducer;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceContext;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.GrIntroduceHandlerBase;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.field.GroovyInplaceFieldValidator;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFileBase;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.refactoring.introduce.StringPartInfo;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * @author Max Medvedev
 * @since 2013-08-29
 */
public class GrInplaceConstantIntroducer extends GrAbstractInplaceIntroducer<GrIntroduceConstantSettings> {
    private final GrInplaceIntroduceConstantPanel myPanel;
    private final GrIntroduceContext myContext;
    private final String[] mySuggestedNames;

    @RequiredUIAccess
    @RequiredReadAction
    public GrInplaceConstantIntroducer(GrIntroduceContext context, OccurrencesChooser.ReplaceChoice choice) {
        super(RefactoringLocalize.introduceConstantTitle().get(), choice, context);

        myContext = context;

        myPanel = new GrInplaceIntroduceConstantPanel();

        GrVariable localVar = GrIntroduceHandlerBase.resolveLocalVar(context);
        if (localVar != null) {
            List<String> result = new SmartList<>(localVar.getName());

            GrExpression initializer = localVar.getInitializerGroovy();
            if (initializer != null) {
                ContainerUtil.addAll(
                    result,
                    GroovyNameSuggestionUtil.suggestVariableNames(initializer, new GroovyInplaceFieldValidator(context), true)
                );
            }
            mySuggestedNames = ArrayUtil.toStringArray(result);
        }
        else {
            GrExpression expression = context.getExpression();
            assert expression != null;
            mySuggestedNames = GroovyNameSuggestionUtil.suggestVariableNames(expression, new GroovyInplaceFieldValidator(context), true);
        }
    }

    @Override
    protected String getActionName() {
        return GrIntroduceConstantHandler.REFACTORING_NAME.get();
    }

    @Override
    protected String[] suggestNames(boolean replaceAll, @Nullable GrVariable variable) {
        return mySuggestedNames;
    }

    @Override
    protected @Nullable Component getComponent() {
        return myPanel.getRootPane();
    }

    @Override
    protected void saveSettings(GrVariable variable) {

    }

    @Override
    @RequiredUIAccess
    protected @Nullable GrVariable runRefactoring(GrIntroduceContext context, GrIntroduceConstantSettings settings, boolean processUsages) {
        GrIntroduceConstantProcessor processor = new GrIntroduceConstantProcessor(context, settings);
        if (processUsages) {
            return runWithChecks(processor, context, settings);
        }
        return refactorInWriteAction(() -> {
            PsiElement scope = context.getScope();
            return processor
                .addDeclaration(scope instanceof GroovyFileBase fileBase ? fileBase.getScriptClass() : (PsiClass) scope)
                .getVariables()[0];
        });
    }

    /**
     * {@link GrIntroduceConstantProcessor#run()} with its checks made before the write action: they talk to the user, and nothing
     * waits for the user under the write lock. The question about a field which already has the name is asked without waiting for
     * the answer; then null is returned, and the constant is introduced later, when the user agreed.
     */
    @RequiredUIAccess
    private @Nullable GrVariable runWithChecks(GrIntroduceConstantProcessor processor,
                                               GrIntroduceContext context,
                                               GrIntroduceConstantSettings settings) {
        PsiClass targetClass = settings.getTargetClass();
        if (targetClass == null || processor.showErrors(targetClass)) {
            return null;
        }

        PsiField oldField = processor.findExistingField(targetClass);
        if (oldField == null) {
            return refactorInWriteAction(() -> processor.doRun(targetClass));
        }

        UIAccess uiAccess = UIAccess.current();
        processor.askFieldExists(oldField)
            .whenCompleteAsync((yes, error) -> {
                // the template and the command of performRefactoring() are over by now
                if (!Boolean.TRUE.equals(yes) || myProject.isDisposed() || !targetClass.isValid()
                    || (context.getExpression() == null && context.getVar() == null)) {
                    return;
                }
                CommandProcessor.getInstance().newCommand()
                    .project(myProject)
                    .name(LocalizeValue.ofNullable(getCommandName()))
                    .groupId(getCommandName())
                    .inWriteAction()
                    .run(() -> processor.doRun(targetClass));
            }, uiAccess)
            .whenComplete((yes, error) -> {
                if (error != null) {
                    LOG.error(error);
                }
            });
        return null;
    }

    @Override
    protected @Nullable GrIntroduceConstantSettings getInitialSettingsForInplace(GrIntroduceContext context,
                                                                                 OccurrencesChooser.ReplaceChoice choice,
                                                                                 String[] names) {
        return new GrIntroduceConstantSettings() {
            @Override
            public String getVisibilityModifier() {
                return PsiModifier.PUBLIC;
            }

            @Override
            public @Nullable PsiClass getTargetClass() {
                return (PsiClass) context.getScope();
            }

            @Override
            public @Nullable String getName() {
                return names[0];
            }

            @Override
            public boolean replaceAllOccurrences() {
                return isReplaceAllOccurrences();
            }

            @Override
            @RequiredReadAction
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
    protected GrIntroduceConstantSettings getSettings() {
        return new GrIntroduceConstantSettings() {
            @Override
            public String getVisibilityModifier() {
                return PsiModifier.PUBLIC;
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
                return GrInplaceConstantIntroducer.this.getSelectedType();
            }

            @Override
            public @Nullable PsiClass getTargetClass() {
                return (PsiClass) myContext.getScope();
            }
        };
    }

    @Override
    @RequiredReadAction
    protected @Nullable PsiElement checkLocalScope() {
        return ((PsiField) getVariable()).getContainingClass();
    }


    @Override
    @RequiredUIAccess
    protected boolean performRefactoring() {
        if (myPanel.isMoveToAnotherClass()) {
            try {
                myEditor.putUserData(INTRODUCE_RESTART, true);
                myEditor.putUserData(ACTIVE_INTRODUCE, this);
                GrIntroduceConstantHandler constantHandler = new GrIntroduceConstantHandler();
                GrVariable localVariable = getLocalVariable();
                constantHandler.getContextAndInvoke(myProject, myEditor, ((GrExpression) myExpr), localVariable, null);
            }
            finally {
                myEditor.putUserData(INTRODUCE_RESTART, false);
                myEditor.putUserData(ACTIVE_INTRODUCE, null);
                releaseResources();
                if (myLocalMarker != null) {
                    myLocalMarker.dispose();
                }
                if (myExprMarker != null) {
                    myExprMarker.dispose();
                }
            }
            return false;
        }
        return super.performRefactoring();
    }


    public class GrInplaceIntroduceConstantPanel {
        private final CheckBox myMoveToAnotherClassJBCheckBox;
        private final VerticalLayout myRootPane;
        private final Component myPreview;

        @RequiredUIAccess
        public GrInplaceIntroduceConstantPanel() {
            myPreview = getPreviewComponent();

            myMoveToAnotherClassJBCheckBox = CheckBox.create(LocalizeValue.localizeTODO("&Move to another class"), false);
            myMoveToAnotherClassJBCheckBox.setFocusable(false);

            myRootPane = VerticalLayout.create();
            myRootPane.add(myPreview);
            myRootPane.add(myMoveToAnotherClassJBCheckBox);
        }

        public boolean isMoveToAnotherClass() {
            return myMoveToAnotherClassJBCheckBox.getValue();
        }

        public Component getRootPane() {
            return myRootPane;
        }
    }
}
