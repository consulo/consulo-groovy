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
package org.jetbrains.plugins.groovy.impl.codeInspection;

import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiType;
import consulo.annotation.component.ComponentScope;
import consulo.annotation.component.ServiceAPI;
import consulo.application.Application;
import consulo.language.editor.inspection.LocalQuickFix;
import org.jetbrains.plugins.groovy.impl.lang.GrCreateClassKind;
import org.jetbrains.plugins.groovy.lang.psi.GrReferenceElement;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.arguments.GrArgumentLabel;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.arguments.GrNamedArgument;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrMethodCall;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrNewExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameter;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrTypeDefinition;
import org.jetbrains.plugins.groovy.lang.psi.api.util.GrVariableDeclarationOwner;

@ServiceAPI(ComponentScope.APPLICATION)
public abstract class GroovyQuickFixFactory {
  public static GroovyQuickFixFactory getInstance() {
    return Application.get().getInstance(GroovyQuickFixFactory.class);
  }

  public abstract LocalQuickFix createDynamicMethodFix(GrReferenceExpression expression, PsiType[] types);

  public abstract LocalQuickFix createDynamicPropertyFix(GrReferenceExpression expression);

  public abstract LocalQuickFix createGroovyAddImportAction(GrReferenceElement element);

  public abstract LocalQuickFix createClassFromNewAction(GrNewExpression parent);

  public abstract LocalQuickFix createClassFixAction(GrReferenceElement element, GrCreateClassKind anInterface);

  public abstract LocalQuickFix createCreateFieldFromUsageFix(GrReferenceExpression expr);

  public abstract LocalQuickFix createCreateGetterFromUsageFix(GrReferenceExpression expr, PsiClass aClass);

  public abstract LocalQuickFix createCreateSetterFromUsageFix(GrReferenceExpression expr);

  public abstract LocalQuickFix createCreateMethodFromUsageFix(GrReferenceExpression expr);

  public abstract LocalQuickFix createCreateLocalVariableFromUsageFix(GrReferenceExpression expr,
                                                                        GrVariableDeclarationOwner owner);

  public abstract LocalQuickFix createCreateParameterFromUsageFix(GrReferenceExpression expr);

  public abstract LocalQuickFix createGroovyStaticImportMethodFix(GrMethodCall parent);

  public abstract GroovyFix createRenameFix();

  public abstract GroovyFix createReplaceWithImportFix();

  public abstract LocalQuickFix createGrMoveToDirFix(String actual);

  public abstract LocalQuickFix createCreateFieldFromConstructorLabelFix(GrTypeDefinition element,
                                                                         GrNamedArgument argument);

  public abstract LocalQuickFix createDynamicPropertyFix(GrArgumentLabel label, PsiClass element);

  public abstract GroovyFix createAddMethodFix(String methodName, GrTypeDefinition aClass);

  public abstract GroovyFix createAddClassToExtendsFix(GrTypeDefinition aClass, String comparable);

  public abstract LocalQuickFix createOptimizeImportsFix(boolean onTheFly);

  public abstract LocalQuickFix createRemoveUnusedGrParameterFix(GrParameter parameter);

  public abstract LocalQuickFix createInvestigateFix(String reason);
}
