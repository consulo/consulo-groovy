/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package org.jetbrains.plugins.groovy.impl.refactoring.inline;

import com.intellij.java.impl.refactoring.HelpID;
import com.intellij.java.impl.refactoring.JavaRefactoringSettings;
import com.intellij.java.language.psi.PsiField;
import com.intellij.java.language.psi.PsiSubstitutor;
import com.intellij.java.language.psi.util.PsiFormatUtil;
import consulo.language.editor.refactoring.RefactoringBundle;
import consulo.language.editor.refactoring.inline.InlineOptionsDialog;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import org.jspecify.annotations.Nullable;

/**
 * Asks how to inline a Groovy field - the refactoring itself runs once the dialog is closed.
 */
class InlineGroovyFieldDialog extends InlineOptionsDialog {
  public static final String REFACTORING_NAME = RefactoringBundle.message("inline.field.title");

  private final PsiField myField;

  public InlineGroovyFieldDialog(Project project, PsiField field, boolean invokedOnReference) {
    super(project, field, RefactoringLocalize.inlineFieldTitle());
    myField = field;
    myInvokedOnReference = invokedOnReference;
  }

  @Override
  protected LocalizeValue getNameLabelText() {
    String fieldText = PsiFormatUtil.formatVariable(myField, PsiFormatUtil.SHOW_NAME | PsiFormatUtil.SHOW_TYPE, PsiSubstitutor.EMPTY);
    return RefactoringLocalize.inlineFieldFieldNameLabel(fieldText);
  }

  @Override
  protected LocalizeValue getBorderTitle() {
    return RefactoringLocalize.inlineFieldBorderTitle();
  }

  @Override
  protected LocalizeValue getInlineThisText() {
    return RefactoringLocalize.thisReferenceOnlyAndKeepTheField();
  }

  @Override
  protected LocalizeValue getInlineAllText() {
    return RefactoringLocalize.allReferencesAndRemoveTheField();
  }

  @Override
  protected boolean isInlineThis() {
    return JavaRefactoringSettings.getInstance().INLINE_FIELD_THIS;
  }

  @Override
  protected boolean hasPreviewButton() {
    return false;
  }

  @Override
  @RequiredUIAccess
  protected void doAction() {
    if (isInlineChoiceEnabled()) {
      JavaRefactoringSettings.getInstance().INLINE_FIELD_THIS = isInlineThisOnly();
    }
    closeOKAction();
  }

  @Override
  public @Nullable String getHelpId() {
    return HelpID.INLINE_FIELD;
  }
}
