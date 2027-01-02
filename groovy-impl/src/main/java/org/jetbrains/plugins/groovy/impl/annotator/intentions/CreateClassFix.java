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
package org.jetbrains.plugins.groovy.impl.annotator.intentions;

import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.ReadAction;
import consulo.application.WriteAction;
import consulo.application.concurrent.coroutine.WriteLock;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.editor.FileModificationService;
import consulo.language.editor.hint.HintManager;
import consulo.language.editor.inspection.LocalQuickFix;
import consulo.language.editor.inspection.ProblemDescriptor;
import consulo.language.psi.*;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.language.util.ModuleUtilCore;
import consulo.module.Module;
import consulo.project.Project;
import consulo.ui.UIAction;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.util.concurrent.coroutine.Coroutine;
import consulo.util.concurrent.coroutine.CoroutineScope;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.impl.actions.GroovyTemplates;
import org.jetbrains.plugins.groovy.impl.intentions.base.IntentionUtils;
import org.jetbrains.plugins.groovy.impl.lang.GrCreateClassKind;
import org.jetbrains.plugins.groovy.impl.template.expressions.ChooseTypeExpression;
import org.jetbrains.plugins.groovy.lang.psi.GrReferenceElement;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFile;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFileBase;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrNewExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrTypeDefinition;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrCodeReferenceElement;
import org.jetbrains.plugins.groovy.lang.psi.expectedTypes.SupertypeConstraint;
import org.jetbrains.plugins.groovy.lang.psi.expectedTypes.TypeConstraint;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.TypesUtil;
import org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil;

/**
 * @author ilyas
 */
public abstract class CreateClassFix {
    public static LocalQuickFix createClassFromNewAction(final GrNewExpression expression) {
        return new CreateClassActionBase(GrCreateClassKind.CLASS, expression.getReferenceElement()) {
            @Override
            @RequiredUIAccess
            protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor)
                throws IncorrectOperationException {
                PsiFile file = element.getContainingFile();
                if (!(file instanceof GroovyFileBase)) {
                    return;
                }
                GroovyFileBase groovyFile = (GroovyFileBase)file;
                PsiManager manager = myRefElement.getManager();

                String qualifier = ReadAction.compute(() -> groovyFile instanceof GroovyFile ? groovyFile.getPackageName() : "");
                String name = ReadAction.compute(myRefElement::getReferenceName);
                Module module = ReadAction.compute(file::getModule);

                PsiDirectory targetDirectory = getTargetDirectory(project, qualifier, name, module, getName());
                if (targetDirectory == null) {
                    return;
                }

                GrTypeDefinition targetClass =
                    createClassByType(targetDirectory, name, manager, myRefElement, GroovyTemplates.GROOVY_CLASS, true);
                if (targetClass == null) {
                    return;
                }

                PsiType[] argTypes = getArgTypes(myRefElement);
                if (argTypes != null && argTypes.length > 0) {
                    generateConstructor(myRefElement, name, argTypes, targetClass, project);
                    bindRef(targetClass, myRefElement);
                }
                else {
                    bindRef(targetClass, myRefElement);
                    IntentionUtils.positionCursor(project, targetClass.getContainingFile(), targetClass);
                }
            }
        };
    }

    @Nullable
    private static PsiType[] getArgTypes(GrReferenceElement refElement) {
        return ReadAction.compute(() -> PsiUtil.getArgumentTypes(refElement, false));
    }

    private static void generateConstructor(
        @Nonnull PsiElement refElement,
        @Nonnull String name,
        @Nonnull PsiType[] argTypes,
        @Nonnull GrTypeDefinition targetClass,
        @Nonnull Project project
    ) {
        WriteAction.run(() -> {
            ChooseTypeExpression[] paramTypesExpressions = new ChooseTypeExpression[argTypes.length];
            String[] paramTypes = new String[argTypes.length];
            String[] paramNames = new String[argTypes.length];

            for (int i = 0; i < argTypes.length; i++) {
                PsiType argType = argTypes[i];
                if (argType == null) {
                    argType = TypesUtil.getJavaLangObject(refElement);
                }
                paramTypes[i] = "Object";
                paramNames[i] = "o" + i;
                TypeConstraint[] constraints = {SupertypeConstraint.create(argType)};
                paramTypesExpressions[i] = new ChooseTypeExpression(constraints, refElement.getManager(), targetClass.getResolveScope());
            }

            GrMethod method =
                GroovyPsiElementFactory.getInstance(project).createConstructorFromText(name, paramTypes, paramNames, "{\n}");

            method = (GrMethod) targetClass.addBefore(method, null);
            PsiElement context = PsiTreeUtil.getParentOfType(refElement, PsiMethod.class, PsiClass.class, PsiFile.class);
            IntentionUtils.createTemplateForMethod(
                argTypes,
                paramTypesExpressions,
                method,
                targetClass,
                new TypeConstraint[0],
                true,
                context
            );
        });
    }

    public static LocalQuickFix createClassFixAction(final GrReferenceElement refElement, GrCreateClassKind type) {
        return new CreateClassActionBase(type, refElement) {
            @Override
            @RequiredUIAccess
            protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor)
                throws IncorrectOperationException {
                PsiFile file = element.getContainingFile();
                if (!(file instanceof GroovyFileBase)) {
                    return;
                }
                GroovyFileBase groovyFile = (GroovyFileBase)file;

                PsiElement qualifier = myRefElement.getQualifier();

                if (qualifier == null || qualifier instanceof GrReferenceElement refElem && refElem.resolve() instanceof PsiPackage) {
                    createTopLevelClass(project, groovyFile);
                }
                else {
                    createInnerClass(project, editor, qualifier);
                }
            }

            @RequiredReadAction
            private void createInnerClass(Project project, Editor editor, PsiElement qualifier) {
                PsiElement resolved = resolveQualifier(qualifier);
                if (!(resolved instanceof PsiClass)) {
                    return;
                }

                JVMElementFactory factory = JVMElementFactories.getFactory(resolved.getLanguage(), project);
                if (factory == null) {
                    return;
                }

                String name = myRefElement.getReferenceName();
                PsiClass template = createTemplate(factory, name);

                if (template == null) {
                    project.getApplication().invokeLater(() -> {
                        if (editor != null && editor.getComponent().isDisplayable()) {
                            HintManager.getInstance().showErrorHint(editor, GroovyIntentionLocalize.cannotCreateClass());
                        }
                    });
                    return;
                }

                // may ask the user to make the file writable - stays on UI thread, before the write
                if (!FileModificationService.getInstance().preparePsiElementForWrite(resolved)) {
                    return;
                }

                CoroutineScope.launchAsync(project.coroutineContext(), () -> Coroutine
                    .first(WriteLock.<Object, PsiClass>apply(ignored -> {
                        PsiClass added = (PsiClass)resolved.add(template);
                        PsiModifierList modifierList = added.getModifierList();
                        if (modifierList != null) {
                            modifierList.setModifierProperty(PsiModifier.STATIC, true);
                        }
                        return added;
                    }))
                    .then(UIAction.<PsiClass, Object>apply(added -> {
                        IntentionUtils.positionCursor(project, added.getContainingFile(), added);
                        return null;
                    })));
            }

            @Nullable
            @RequiredReadAction
            private PsiElement resolveQualifier(@Nonnull PsiElement qualifier) {
                if (qualifier instanceof GrCodeReferenceElement codeReferenceElement) {
                    return codeReferenceElement.resolve();
                }
                else if (qualifier instanceof GrExpression expression) {
                    PsiType type = expression.getType();
                    if (type instanceof PsiClassType classType) {
                        return classType.resolve();
                    }
                    else if (qualifier instanceof GrReferenceExpression referenceExpression) {
                        PsiElement resolved = referenceExpression.resolve();
                        if (resolved instanceof PsiClass || resolved instanceof PsiPackage) {
                            return resolved;
                        }
                    }
                }

                return null;
            }

            @Nullable
            private PsiClass createTemplate(JVMElementFactory factory, String name) {
                return switch (getType()) {
                    case ENUM -> factory.createEnum(name);
                    case TRAIT -> factory instanceof GroovyPsiElementFactory psiElemFactory ? psiElemFactory.createTrait(name) : null;
                    case CLASS -> factory.createClass(name);
                    case INTERFACE -> factory.createInterface(name);
                    case ANNOTATION -> factory.createAnnotationType(name);
                    default -> null;
                };
            }

            @RequiredUIAccess
            private void createTopLevelClass(@Nonnull Project project, @Nonnull GroovyFileBase file) {
                String pack = getPackage(file);
                PsiManager manager = PsiManager.getInstance(project);
                String name = myRefElement.getReferenceName();
                assert name != null;
                Module module = ModuleUtilCore.findModuleForPsiElement(file);
                PsiDirectory targetDirectory = getTargetDirectory(project, pack, name, module, getName());
                if (targetDirectory == null) {
                    return;
                }

                String templateName = getTemplateName(getType());
                PsiClass targetClass =
                    createClassByType(targetDirectory, name, manager, myRefElement, templateName, true);
                if (targetClass == null) {
                    return;
                }

                bindRef(targetClass, myRefElement);
                IntentionUtils.positionCursor(project, targetClass.getContainingFile(), targetClass);
            }

            @Nonnull
            private String getPackage(@Nonnull PsiClassOwner file) {
                PsiElement qualifier = myRefElement.getQualifier();
                if (qualifier instanceof GrReferenceElement referenceElement
                    && referenceElement.resolve() instanceof PsiPackage psiPackage) {
                    return psiPackage.getQualifiedName();
                }
                return file instanceof GroovyFile ? file.getPackageName() : "";
            }

            @Override
            @RequiredReadAction
            public boolean isAvailable(ProblemDescriptor descriptor) {
                if (!super.isAvailable(descriptor)) {
                    return false;
                }

                PsiElement qualifier = myRefElement.getQualifier();
                return qualifier == null || resolveQualifier(qualifier) != null;
            }
        };
    }

    @RequiredUIAccess
    private static void bindRef(@Nonnull PsiClass targetClass, @Nonnull GrReferenceElement ref) {
        targetClass.getApplication().runWriteAction(() -> {
            PsiElement newRef = ref.bindToElement(targetClass);
            JavaCodeStyleManager.getInstance(targetClass.getProject()).shortenClassReferences(newRef);
        });
    }

    private static String getTemplateName(GrCreateClassKind createClassKind) {
        return switch (createClassKind) {
            case TRAIT -> GroovyTemplates.GROOVY_TRAIT;
            case ENUM -> GroovyTemplates.GROOVY_ENUM;
            case CLASS -> GroovyTemplates.GROOVY_CLASS;
            case INTERFACE -> GroovyTemplates.GROOVY_INTERFACE;
            case ANNOTATION -> GroovyTemplates.GROOVY_ANNOTATION;
            default -> null;
        };
    }
}
