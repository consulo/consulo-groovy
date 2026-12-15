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
package org.jetbrains.plugins.groovy.impl.annotator.intentions.dynamic;

import consulo.util.concurrent.coroutine.Coroutine;
import consulo.navigation.NavigationResult;
import consulo.navigation.NavigationRequest;
import consulo.navigation.Navigatable;
import consulo.navigation.NavigateOptions;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.content.scope.SearchScope;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.content.scope.ProjectScopes;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.ex.awt.tree.TreeUtil;
import consulo.ui.ex.awt.tree.table.ListTreeTableModelOnColumns;
import consulo.ui.ex.awt.tree.table.TreeTable;
import consulo.ui.image.Image;
import consulo.util.collection.ArrayUtil;
import consulo.util.collection.ContainerUtil;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.JetgroovyIcons;
import org.jetbrains.plugins.groovy.impl.annotator.intentions.QuickfixUtil;
import org.jetbrains.plugins.groovy.impl.annotator.intentions.dynamic.elements.DClassElement;
import org.jetbrains.plugins.groovy.impl.annotator.intentions.dynamic.elements.DMethodElement;
import org.jetbrains.plugins.groovy.impl.lang.psi.impl.synthetic.GrDynamicImplicitElement;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameter;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrTypeElement;
import org.jetbrains.plugins.groovy.lang.psi.impl.synthetic.GrLightMethodBuilder;
import org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil;
import org.jspecify.annotations.Nullable;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * @author Dmitry.Krasilschikov
 * @since 2008-02-21
 */
public class GrDynamicImplicitMethod extends GrLightMethodBuilder implements GrDynamicImplicitElement {
    private static final Logger LOG = Logger.getInstance(GrDynamicImplicitMethod.class);

    private final String myContainingClassName;
    private final List<ParamInfo> myParamInfos;
    private final String myReturnType;

    public GrDynamicImplicitMethod(
        PsiManager manager,
        String name,
        String containingClassName,
        boolean isStatic,
        List<ParamInfo> paramInfos,
        String returnType
    ) {
        super(manager, name);
        myContainingClassName = containingClassName;
        myParamInfos = paramInfos;
        setOriginInfo("dynamic method");

        if (isStatic) {
            addModifier(PsiModifier.STATIC);
        }

        for (ParamInfo pair : paramInfos) {
            addParameter(pair.name, pair.type, false);
        }

        setReturnType(returnType, getResolveScope());
        myReturnType = returnType;
    }

    @Override
    public String getContainingClassName() {
        return myContainingClassName;
    }

    @Override
    public @Nullable PsiClass getContainingClassElement() {
        return JavaPsiFacade.getInstance(getProject()).findClass(
            myContainingClassName,
            (GlobalSearchScope) ProjectScopes.getAllScope(getProject())
        );
    }

    @Override
    @RequiredWriteAction
    public PsiElement setName(@Nonnull String name) throws IncorrectOperationException {
        String[] argumentsTypes = QuickfixUtil.getArgumentsTypes(myParamInfos);
        DynamicManager.getInstance(getProject()).replaceDynamicMethodName(getContainingClassName(), getName(), name, argumentsTypes);

        return super.setName(name);
    }

    @Override
    public GrDynamicImplicitMethod copy() {
        return new GrDynamicImplicitMethod(myManager, getName(), getContainingClassName(),
            hasModifierProperty(PsiModifier.STATIC), ContainerUtil.newArrayList(myParamInfos), myReturnType
        );
    }

    @Override
    @RequiredReadAction
    public boolean isValid() {
        return true;
    }

    @Override
    public PsiFile getContainingFile() {
        PsiClass psiClass = getContainingClassElement();
        if (psiClass == null) {
            return null;
        }

        return psiClass.getContainingFile();
    }

    @Override
    @Nullable
    public PsiClass getContainingClass() {
        return Application.get().runReadAction((Supplier<PsiClass>) () -> {
            try {
                GrTypeElement typeElement = GroovyPsiElementFactory.getInstance(getProject()).createTypeElement(myContainingClassName);
                if (typeElement == null) {
                    return null;
                }

                PsiType type = typeElement.getType();
                if (!(type instanceof PsiClassType)) {
                    return null;
                }

                return ((PsiClassType) type).resolve();
            }
            catch (IncorrectOperationException e) {
                LOG.error(e);
                return null;
            }
        });
    }

    @Override
    public String toString() {
        return "DynamicMethod:" + getName();
    }

    @Override
    @Nonnull
    public SearchScope getUseScope() {
        return GlobalSearchScope.projectScope(getProject());
    }

    @Override
    public Coroutine<NavigationRequest, NavigationResult> navigateAsync() {
        return Navigatable.uiNavigation(request -> DynamicToolWindowWrapper.getInstance(getProject()).getToolWindow().activate(
            () -> {
                DynamicToolWindowWrapper toolWindowWrapper = DynamicToolWindowWrapper.getInstance(getProject());
                TreeTable treeTable = toolWindowWrapper.getTreeTable();
                ListTreeTableModelOnColumns model = toolWindowWrapper.getTreeTableModel();

                Object root = model.getRoot();

                if (root == null || !(root instanceof DefaultMutableTreeNode)) {
                    return;
                }

                DefaultMutableTreeNode treeRoot = ((DefaultMutableTreeNode) root);
                DefaultMutableTreeNode desiredNode;

                JavaPsiFacade facade = JavaPsiFacade.getInstance(getProject());
                PsiClassType fqClassName = facade.getElementFactory().createTypeByFQClassName
                    (myContainingClassName, (GlobalSearchScope) ProjectScopes.getAllScope(getProject()));
                PsiClass psiClass = fqClassName.resolve();
                if (psiClass == null) {
                    return;
                }

                PsiClass trueClass = null;
                DMethodElement methodElement = null;

                GrParameter[] parameters = getParameters();

                List<String> parameterTypes = new ArrayList<>();
                for (GrParameter parameter : parameters) {
                    String type = parameter.getType().getCanonicalText();
                    parameterTypes.add(type);
                }

                for (PsiClass aSuper : PsiUtil.iterateSupers(psiClass, true)) {
                    methodElement = DynamicManager.getInstance(getProject()).findConcreteDynamicMethod(
                        aSuper.getQualifiedName(),
                        getName(),
                        ArrayUtil.toStringArray(parameterTypes)
                    );

                    if (methodElement != null) {
                        trueClass = aSuper;
                        break;
                    }
                }

                if (trueClass == null) {
                    return;
                }
                DefaultMutableTreeNode classNode = TreeUtil.findNodeWithObject(
                    treeRoot,
                    new DClassElement(getProject(), trueClass.getQualifiedName())
                );

                if (classNode == null) {
                    return;
                }
                desiredNode = TreeUtil.findNodeWithObject(classNode, methodElement);

                if (desiredNode == null) {
                    return;
                }
                TreePath path = TreeUtil.getPathFromRoot(desiredNode);

                treeTable.getTree().expandPath(path);
                treeTable.getTree().setSelectionPath(path);
                treeTable.getTree().fireTreeExpanded(path);

                //        ToolWindowManager.getInstance(myProject).getFocusManager().requestFocus(treeTable, true);
                treeTable.revalidate();
                treeTable.repaint();
            },
            true
        ));
    }

    @Override
    public NavigateOptions calcNavigateOptions() {
        return NavigateOptions.NAVIGATE;
    }

    @Override
    public boolean isWritable() {
        return true;
    }

    @Override
    public LocalizeValue getPresentableText() {
        return LocalizeValue.of(getName());
    }

    @Override
    public @Nullable String getLocationString() {
        return null;
    }

    @Override
    public Image getIcon() {
        return JetgroovyIcons.Groovy.Method;
    }
}
