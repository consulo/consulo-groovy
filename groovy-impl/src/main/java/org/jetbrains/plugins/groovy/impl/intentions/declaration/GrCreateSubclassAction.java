/*
 * Copyright 2000-2012 JetBrains s.r.o.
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
package org.jetbrains.plugins.groovy.impl.intentions.declaration;

import com.intellij.java.impl.codeInsight.CodeInsightUtil;
import com.intellij.java.impl.codeInsight.daemon.impl.quickfix.CreateFromUsageBaseFix;
import com.intellij.java.impl.codeInsight.intention.impl.CreateClassDialog;
import com.intellij.java.impl.codeInsight.intention.impl.CreateSubclassAction;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiElementFactory;
import com.intellij.java.language.psi.PsiTypeParameter;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import consulo.application.ApplicationManager;
import consulo.application.Result;
import consulo.document.util.TextRange;
import consulo.fileEditor.history.IdeDocumentHistory;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.WriteCommandAction;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.localize.CodeInsightLocalize;
import consulo.language.editor.template.Template;
import consulo.language.editor.template.TemplateBuilder;
import consulo.language.editor.template.TemplateBuilderFactory;
import consulo.language.editor.template.event.TemplateEditingAdapter;
import consulo.language.psi.*;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.UIAccess;
import consulo.ui.ex.awt.Messages;
import consulo.util.lang.ref.Ref;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.actions.GroovyTemplates;
import org.jetbrains.plugins.groovy.impl.annotator.intentions.CreateClassActionBase;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrExtendsClause;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrImplementsClause;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrTypeDefinition;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrCodeReferenceElement;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrTypeParameterList;

import java.util.List;

/**
 * @author Max Medvedev
 */
public class GrCreateSubclassAction extends CreateSubclassAction {
    private static final Logger LOG = Logger.getInstance(GrCreateSubclassAction.class);

    @Override
    public String getId() {
        return "groovy.GrCreateSubclassAction";
    }

    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{GroovyIntentionLocalize.intentionGroupGroovyDeclaration()};
    }

    @Override
    public LocalizeValue getDescription() {
        return GroovyIntentionLocalize.intentionGrCreateSubclassDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionGrCreateSubclassBefore(),
            GroovyIntentionLocalize.intentionGrCreateSubclassAfter()
        ));
    }

    @Override
    protected boolean isSupportedLanguage(PsiClass aClass) {
        return aClass.getLanguage() == GroovyFileType.GROOVY_LANGUAGE;
    }

    @Override
    protected void createTopLevelClass(PsiClass psiClass) {
        CreateClassDialog dlg = chooseSubclassToCreate(psiClass);
        if (dlg != null) {
            createSubclassGroovy((GrTypeDefinition) psiClass, dlg.getTargetDirectory(), dlg.getClassName());
        }
    }

    @Nullable
    public static PsiClass createSubclassGroovy(
        final GrTypeDefinition psiClass,
        final PsiDirectory targetDirectory,
        final String className
    ) {
        final Project project = psiClass.getProject();
        final Ref<GrTypeDefinition> targetClass = new Ref<GrTypeDefinition>();

        new WriteCommandAction(project, getTitle(psiClass).get(), getTitle(psiClass).get()) {
            @Override
            protected void run(Result result) throws Throwable {
                IdeDocumentHistory.getInstance(project).includeCurrentPlaceAsChangePlace();

                GrTypeParameterList oldTypeParameterList = psiClass.getTypeParameterList();

                try {
                    targetClass.set(CreateClassActionBase.createClassByType(
                        targetDirectory,
                        className,
                        PsiManager.getInstance(project),
                        psiClass,
                        GroovyTemplates.GROOVY_CLASS,
                        true
                    ));
                }
                catch (final IncorrectOperationException e) {
                    ApplicationManager.getApplication().invokeLater(new Runnable() {
                        @Override
                        public void run() {
                            Messages.showErrorDialog(
                                project,
                                CodeInsightLocalize.intentionErrorCannotCreateClassMessage(className) +
                                    "\n" + e.getLocalizedMessage(),
                                CodeInsightLocalize.intentionErrorCannotCreateClassTitle().get()
                            );
                        }
                    });
                    return;
                }
                startTemplate(oldTypeParameterList, project, psiClass, targetClass.get(), false);
                JavaCodeStyleManager.getInstance(project).shortenClassReferences(targetClass.get());
            }
        }.execute();
        if (targetClass.get() == null) {
            return null;
        }
        if (!ApplicationManager.getApplication().isUnitTestMode() && !psiClass.hasTypeParameters()) {

            GrTypeDefinition createdClass = targetClass.get();
            UIAccess uiAccess = UIAccess.current();
            // the editor is not available at once, the methods are chosen when the file is opened
            CodeInsightUtil.positionCursorAsync(project, createdClass.getContainingFile(), createdClass.getLBrace())
                .whenCompleteAsync((editor, error) -> {
                    if (error != null || editor == null || editor.isDisposed() || project.isDisposed() || !createdClass.isValid()) {
                        return;
                    }
                    chooseAndImplement(psiClass, project, createdClass, editor);
                }, uiAccess);
        }
        return targetClass.get();
    }


    private static void startTemplate(
        GrTypeParameterList oldTypeParameterList,
        final Project project,
        final GrTypeDefinition psiClass,
        GrTypeDefinition targetClass,
        boolean includeClassName
    ) {
        PsiElementFactory jfactory = JavaPsiFacade.getElementFactory(project);
        GroovyPsiElementFactory elementFactory = GroovyPsiElementFactory.getInstance(project);
        GrCodeReferenceElement ref = elementFactory.createCodeReferenceElementFromClass(psiClass);
        try {
            if (psiClass.isInterface()) {
                GrImplementsClause clause = targetClass.getImplementsClause();
                if (clause == null) {
                    clause = (GrImplementsClause) targetClass.addAfter(
                        elementFactory.createImplementsClause(),
                        targetClass.getNameIdentifierGroovy()
                    );
                }
                ref = (GrCodeReferenceElement) clause.add(ref);
            }
            else {
                GrExtendsClause clause = targetClass.getExtendsClause();
                if (clause == null) {
                    clause =
                        (GrExtendsClause) targetClass.addAfter(elementFactory.createExtendsClause(), targetClass.getNameIdentifierGroovy());
                }
                ref = (GrCodeReferenceElement) clause.add(ref);
            }
            if (psiClass.hasTypeParameters() || includeClassName) {
                TemplateBuilder templateBuilder = ApplicationManager.getApplication().isUnitTestMode() ? null
                    : TemplateBuilderFactory.getInstance().createTemplateBuilder(targetClass);

                if (includeClassName && templateBuilder != null) {
                    templateBuilder.replaceElement(targetClass.getNameIdentifier(), targetClass.getName());
                }

                if (oldTypeParameterList != null) {
                    for (PsiTypeParameter parameter : oldTypeParameterList.getTypeParameters()) {
                        PsiElement param =
                            ref.getTypeArgumentList().add(elementFactory.createTypeElement(jfactory.createType(parameter)));
                        if (templateBuilder != null) {
                            templateBuilder.replaceElement(param, param.getText());
                        }
                    }
                }

                GrTypeParameterList typeParameterList = targetClass.getTypeParameterList();
                assert typeParameterList != null;
                typeParameterList.replace(oldTypeParameterList);

                if (templateBuilder != null) {
                    templateBuilder.setEndVariableBefore(ref);
                    Template template = templateBuilder.buildTemplate();
                    template.addEndVariable();

                    final PsiFile containingFile = targetClass.getContainingFile();

                    // the editor is not available at once, the template is started in own command when the file is opened
                    CodeInsightUtil.positionCursor(project, containingFile, targetClass.getLBrace(), editor -> {
                        PsiDocumentManager.getInstance(project).doPostponedOperationsAndUnblockDocument(editor.getDocument());

                        TextRange textRange = targetClass.getTextRange();
                        final int startClassOffset = textRange.getStartOffset();
                        editor.getDocument().deleteString(textRange.getStartOffset(), textRange.getEndOffset());
                        CreateFromUsageBaseFix.startTemplate(editor, template, project, new TemplateEditingAdapter() {
                            @Override
                            public void templateFinished(Template template, boolean brokenOff) {
                                chooseAndImplement(
                                    psiClass,
                                    project,
                                    PsiTreeUtil.getParentOfType(containingFile.findElementAt(startClassOffset), GrTypeDefinition.class),
                                    editor
                                );
                            }
                        }, getTitle(psiClass));
                    });
                }
            }
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
        }
    }
}
