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
package org.jetbrains.plugins.groovy.impl.intentions.base;

import consulo.ui.annotation.RequiredUIAccess;
import java.util.function.Consumer;
import com.intellij.java.impl.codeInsight.CodeInsightUtil;
import com.intellij.java.impl.codeInsight.daemon.impl.quickfix.CreateFromUsageUtils;
import com.intellij.java.impl.codeInsight.daemon.impl.quickfix.CreateMethodFromUsageFix;
import com.intellij.java.language.psi.*;
import consulo.application.ApplicationManager;
import consulo.codeEditor.Editor;
import consulo.document.util.TextRange;
import consulo.fileEditor.FileEditorManager;
import consulo.fileTemplate.FileTemplate;
import consulo.fileTemplate.FileTemplateManager;
import consulo.language.editor.CodeInsightUtilCore;
import consulo.language.editor.template.Template;
import consulo.language.editor.template.TemplateBuilder;
import consulo.language.editor.template.TemplateBuilderFactory;
import consulo.language.editor.template.TemplateManager;
import consulo.language.editor.template.event.TemplateEditingAdapter;
import consulo.language.editor.template.event.TemplateEditingListener;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.virtualFileSystem.VirtualFile;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.actions.GroovyTemplates;
import org.jetbrains.plugins.groovy.impl.template.expressions.ChooseTypeExpression;
import org.jetbrains.plugins.groovy.impl.template.expressions.ParameterNameExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.expectedTypes.TypeConstraint;
import org.jetbrains.plugins.groovy.lang.psi.util.GrTraitUtil;

import jakarta.annotation.Nonnull;

/**
 * User: Dmitry.Krasilschikov
 * Date: 13.11.2007
 */
public class IntentionUtils {

  private static final Logger LOG = Logger.getInstance(IntentionUtils.class);

  public static void createTemplateForMethod(PsiType[] argTypes,
                                             ChooseTypeExpression[] paramTypesExpressions,
                                             PsiMethod method,
                                             PsiClass owner,
                                             TypeConstraint[] constraints,
                                             boolean isConstructor,
                                             @Nonnull final PsiElement context) {

    final Project project = owner.getProject();
    PsiTypeElement typeElement = method.getReturnTypeElement();
    ChooseTypeExpression expr = new ChooseTypeExpression(constraints, PsiManager.getInstance(project),
                                                         context.getResolveScope(), method.getLanguage() == GroovyLanguage.INSTANCE);
    TemplateBuilder builder = TemplateBuilderFactory.getInstance().createTemplateBuilder(method);
    if (!isConstructor) {
      assert typeElement != null;
      builder.replaceElement(typeElement, expr);
    }
    PsiParameter[] parameters = method.getParameterList().getParameters();
    assert parameters.length == argTypes.length;
    for (int i = 0; i < parameters.length; i++) {
      PsiParameter parameter = parameters[i];
      PsiTypeElement parameterTypeElement = parameter.getTypeElement();
      builder.replaceElement(parameterTypeElement, paramTypesExpressions[i]);
      builder.replaceElement(parameter.getNameIdentifier(), new ParameterNameExpression(null));
    }

    PsiCodeBlock body = method.getBody();
    if (body != null) {
      PsiElement lbrace = body.getLBrace();
      assert lbrace != null;
      builder.setEndVariableAfter(lbrace);
    }
    else {
      builder.setEndVariableAfter(method.getParameterList());
    }

    method = CodeInsightUtilCore.forcePsiPostprocessAndRestoreElement(method);
    Template template = builder.buildTemplate();

    final PsiFile targetFile = owner.getContainingFile();
    PsiMethod createdMethod = method;
    // the editor is not available at once, the template is started in own command when the file is opened
    positionCursor(project, targetFile, createdMethod, newEditor -> {
      TextRange range = createdMethod.getTextRange();
      newEditor.getDocument().deleteString(range.getStartOffset(), range.getEndOffset());

      TemplateManager manager = TemplateManager.getInstance(project);


      TemplateEditingListener templateListener = new TemplateEditingAdapter() {
        @Override
        public void templateFinished(Template template, boolean brokenOff) {
          ApplicationManager.getApplication().runWriteAction(new Runnable() {
            @Override
            public void run() {
              PsiDocumentManager.getInstance(project).commitDocument(newEditor.getDocument());
              int offset = newEditor.getCaretModel().getOffset();
              PsiMethod method = PsiTreeUtil.findElementOfClassAtOffset(targetFile, offset - 1,
                                                                        PsiMethod.class, false);
              if (context instanceof PsiMethod) {
                PsiTypeParameter[] typeParameters = ((PsiMethod)context).getTypeParameters();
                if (typeParameters.length > 0) {
                  for (PsiTypeParameter typeParameter : typeParameters) {
                    if (CreateMethodFromUsageFix.checkTypeParam(method, typeParameter)) {
                      JVMElementFactory factory = JVMElementFactories.getFactory(method
                                                                                         .getLanguage(), method.getProject());
                      PsiTypeParameterList list = method.getTypeParameterList();
                      if (list == null) {
                        PsiTypeParameterList newList = factory.createTypeParameterList();
                        list = (PsiTypeParameterList)method.addAfter(newList,
                                                                     method.getModifierList());
                      }
                      list.add(factory.createTypeParameter(typeParameter.getName(),
                                                           typeParameter.getExtendsList().getReferencedTypes()));
                    }
                  }
                }
              }
              if (method != null) {
                try {
                  boolean hasNoReturnType = method.getReturnTypeElement() == null && method
                    instanceof GrMethod;
                  if (hasNoReturnType) {
                    ((GrMethod)method).setReturnType(PsiType.VOID);
                  }
                  if (method.getBody() != null) {
                    FileTemplateManager templateManager = FileTemplateManager.getInstance();
                    FileTemplate fileTemplate = templateManager.getCodeTemplate(GroovyTemplates
                                                                                  .GROOVY_FROM_USAGE_METHOD_BODY);

                    PsiClass containingClass = method.getContainingClass();
                    LOG.assertTrue(!containingClass.isInterface() || GrTraitUtil.isTrait
                      (containingClass), "Interface bodies should be already set up");
                    CreateFromUsageUtils.setupMethodBody(method, containingClass, fileTemplate);
                  }
                  if (hasNoReturnType) {
                    ((GrMethod)method).setReturnType(null);
                  }
                }
                catch (IncorrectOperationException e) {
                  LOG.error(e);
                }

                CreateFromUsageUtils.setupEditor(method, newEditor);
              }
            }
          });
        }
      };
      manager.startTemplate(newEditor, template, templateListener);
    });
  }

  /**
   * Opens the editor at the element, nothing waits for it.
   */
  public static void positionCursor(@Nonnull Project project,
                                    @Nonnull PsiFile targetFile,
                                    @Nonnull PsiElement element) {
    int textOffset = element.getTextOffset();
    VirtualFile virtualFile = targetFile.getVirtualFile();
    if (virtualFile != null) {
      OpenFileDescriptor descriptor = OpenFileDescriptorFactory.getInstance(project).builder(virtualFile).offset(textOffset).build();
      FileEditorManager.getInstance(project).openTextEditorAsync(descriptor, true);
    }
  }

  /**
   * Opens the editor at the element; when it is opened, runs the action with it in a command of its own, under write
   * action. The action is not run when the editor cannot be opened, or the element did not live till then.
   */
  @RequiredUIAccess
  public static void positionCursor(@Nonnull Project project,
                                    @Nonnull PsiFile targetFile,
                                    @Nonnull PsiElement element,
                                    @Nonnull Consumer<Editor> action) {
    int textOffset = element.getTextOffset();
    VirtualFile virtualFile = targetFile.getVirtualFile();
    if (virtualFile == null) {
      return;
    }
    OpenFileDescriptor descriptor = OpenFileDescriptorFactory.getInstance(project).builder(virtualFile).offset(textOffset).build();
    CodeInsightUtil.runInEditor(project, element, FileEditorManager.getInstance(project).openTextEditorAsync(descriptor, true), action);
  }
}
