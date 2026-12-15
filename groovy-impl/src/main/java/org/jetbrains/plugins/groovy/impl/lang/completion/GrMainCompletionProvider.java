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
package org.jetbrains.plugins.groovy.impl.lang.completion;

import com.intellij.java.impl.codeInsight.completion.*;
import com.intellij.java.language.psi.*;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import com.intellij.java.language.psi.codeStyle.VariableKind;
import com.intellij.java.language.psi.util.InheritanceUtil;
import consulo.annotation.access.RequiredReadAction;
import consulo.application.util.matcher.PrefixMatcher;
import consulo.groovy.localize.GroovyLocalize;
import consulo.language.editor.completion.*;
import consulo.language.editor.completion.lookup.LookupElement;
import consulo.language.editor.completion.lookup.LookupElementBuilder;
import consulo.language.editor.completion.lookup.PrioritizedLookupElement;
import consulo.language.editor.refactoring.rename.SuggestedNameInfo;
import consulo.language.impl.psi.LightElement;
import consulo.language.pattern.ElementPattern;
import consulo.language.pattern.PlatformPatterns;
import consulo.language.psi.*;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.ProcessingContext;
import consulo.util.lang.EmptyRunnable;
import consulo.util.lang.StringUtil;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.impl.refactoring.DefaultGroovyVariableNameValidator;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyNameSuggestionUtil;
import org.jetbrains.plugins.groovy.impl.refactoring.inline.InlineMethodConflictSolver;
import org.jetbrains.plugins.groovy.lang.psi.GrReferenceElement;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFile;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.GroovyResolveResult;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrCatchClause;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrField;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariableDeclaration;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameter;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrAccessorMethod;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrGdkMethod;
import org.jetbrains.plugins.groovy.lang.psi.api.toplevel.imports.GrImportStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrCodeReferenceElement;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrTypeParameter;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrTypeParameterList;
import org.jetbrains.plugins.groovy.lang.psi.util.GroovyPropertyUtils;
import org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil;

import java.util.*;
import java.util.function.Consumer;

/**
 * Created by Max Medvedev on 14/05/14
 */
public class GrMainCompletionProvider implements CompletionProvider {
  public static final ElementPattern<PsiElement> AFTER_AT = PlatformPatterns.psiElement().afterLeaf("@");
  public static final ElementPattern<PsiElement> IN_CATCH_TYPE =
    PlatformPatterns.psiElement().afterLeaf(PlatformPatterns.psiElement().withText("(").withParent(GrCatchClause.class));

  @RequiredReadAction
  private static void addUnfinishedMethodTypeParameters(@Nonnull PsiElement position, @Nonnull CompletionResultSet result) {
    GrTypeParameterList candidate = findTypeParameterListCandidate(position);

    if (candidate != null) {
      for (GrTypeParameter p : candidate.getTypeParameters()) {
        result.addElement(new JavaPsiClassReferenceElement(p));
      }
    }
  }

  @RequiredReadAction
  private static void suggestVariableNames(PsiElement context, CompletionResultSet result) {
    PsiElement parent = context.getParent();
    if (GroovyCompletionUtil.isWildcardCompletion(context)) {
      return;
    }
    if (parent instanceof GrVariable) {
      GrVariable variable = (GrVariable)parent;
      if (context.equals(variable.getNameIdentifierGroovy())) {
        PsiType type = variable.getTypeGroovy();
        if (type != null) {
          JavaCodeStyleManager codeStyleManager = JavaCodeStyleManager.getInstance(context.getProject());
          VariableKind kind =
            variable instanceof GrParameter ? VariableKind.PARAMETER : variable instanceof GrField ? VariableKind.FIELD : VariableKind.LOCAL_VARIABLE;
          SuggestedNameInfo suggestedNameInfo = codeStyleManager.suggestVariableName(kind, null, null, type);
          String[] names = suggestedNameInfo.names;
          if (names.length > 0) {
            String name = names[0];
            String newName = InlineMethodConflictSolver.suggestNewName(name, null, parent);
            if (!name.equals(newName)) {
              result.addElement(LookupElementBuilder.create(newName));
              return;
            }
          }
          for (String name : names) {
            result.addElement(LookupElementBuilder.create(name));
          }
        }

        GrExpression initializer = variable.getInitializerGroovy();
        if (initializer != null) {
          for (String name : GroovyNameSuggestionUtil.suggestVariableNames(initializer,
                                                                           new DefaultGroovyVariableNameValidator(variable),
                                                                           variable.hasModifierProperty(PsiModifier.STATIC))) {
            result.addElement(LookupElementBuilder.create(name));
          }
        }
      }
    }
  }

  @Nullable
  @RequiredReadAction
  private static GrReferenceElement findGroovyReference(@Nonnull PsiElement position) {
    if (position.getParent() instanceof GrReferenceElement refElem) {
      return refElem;
    }
    if (couldContainReference(position)) {
      return GroovyPsiElementFactory.getInstance(position.getProject()).createReferenceElementFromText("Foo", position);
    }
    return null;
  }

  @RequiredReadAction
  private static boolean couldContainReference(PsiElement position) {
    return IN_CATCH_TYPE.accepts(position) || AFTER_AT.accepts(position) || GroovyCompletionUtil.isFirstElementAfterPossibleModifiersInVariableDeclaration(
      position,
      true) || GroovyCompletionUtil
      .isTupleVarNameWithoutTypeDeclared(position);
  }

  @RequiredReadAction
  private static @Nullable GrTypeParameterList findTypeParameterListCandidate(@Nonnull PsiElement position) {
    if (position.getParent() instanceof GrVariable variable
      && variable.getParent() instanceof GrVariableDeclaration
      && PsiUtil.skipWhitespacesAndComments(variable.getPrevSibling(), false) instanceof PsiErrorElement errorElem
      && errorElem.getFirstChild() instanceof GrTypeParameterList typeParamList) {
      return typeParamList;
    }
    return null;
  }

  @RequiredReadAction
  public static boolean isClassNamePossible(PsiElement position) {
    if (position.getParent() instanceof GrReferenceElement refElem) {
      return refElem.getQualifier() == null;
    }
    return couldContainReference(position);
  }

  @RequiredReadAction
  private static void addAllClasses(CompletionParameters parameters, CompletionResultSet result, JavaCompletionSession inheritors) {
    addAllClasses(parameters, result::addElement, inheritors, result.getPrefixMatcher());
  }

  @RequiredReadAction
  public static void addAllClasses(CompletionParameters parameters,
                                   Consumer<LookupElement> consumer,
                                   JavaCompletionSession inheritors,
                                   PrefixMatcher matcher) {
    PsiElement position = parameters.getPosition();
    boolean afterNew = JavaClassNameCompletionContributor.AFTER_NEW.accepts(position);
    AllClassesGetter.processJavaClasses(
      parameters,
      matcher,
      parameters.getInvocationCount() <= 1,
      psiClass -> {
        for (JavaPsiClassReferenceElement element : JavaClassNameCompletionContributor.createClassLookupItems(
            psiClass,
            afterNew,
            new GroovyClassNameInsertHandler(),
            thisClass -> !inheritors.alreadyProcessed(thisClass)
        )) {
          consumer.accept(element);
        }
      }
    );
  }

  @Nonnull
  @RequiredReadAction
  static Runnable completeReference(CompletionParameters parameters,
                                    GrReferenceElement reference,
                                    JavaCompletionSession inheritorsHolder,
                                    PrefixMatcher matcher,
                                    final Consumer<LookupElement> _consumer) {
    Consumer<LookupElement> consumer = new Consumer<>() {
      final Set<LookupElement> added = new HashSet<>();

      @Override
      public void accept(LookupElement element) {
        if (added.add(element)) {
          _consumer.accept(element);
        }
      }
    };

    Map<PsiModifierListOwner, LookupElement> staticMembers = new HashMap<>();
    PsiElement qualifier = reference.getQualifier();
    PsiType qualifierType = qualifier instanceof GrExpression expr ? expr.getType() : null;

    if (reference instanceof GrReferenceExpression ref && (qualifier instanceof GrExpression || qualifier == null)) {
      for (String string : CompleteReferencesWithSameQualifier.getVariantsWithSameQualifier(ref, matcher, (GrExpression)qualifier)) {
        consumer.accept(LookupElementBuilder.create(string).withItemTextUnderlined(true));
      }
      if (parameters.getInvocationCount() < 2
        && qualifier != null
        && qualifierType == null
        && !(qualifier instanceof GrReferenceExpression qRef && qRef.resolve() instanceof PsiJavaPackage)) {
        if (parameters.getInvocationCount() == 1) {
          showInfo();
        }
        return EmptyRunnable.INSTANCE;
      }
    }

    List<LookupElement> zeroPriority = new ArrayList<>();

    GroovyCompletionUtil.processVariants(reference, matcher, parameters, lookupElement -> {
      Object object = lookupElement.getObject();
      if (object instanceof GroovyResolveResult) {
        object = ((GroovyResolveResult)object).getElement();
      }

      if (isLightElementDeclaredDuringCompletion(object)) {
        return;
      }

      if (!(lookupElement instanceof LookupElementBuilder) && inheritorsHolder.alreadyProcessed(lookupElement)) {
        return;
      }

      if (object instanceof PsiMember && JavaCompletionUtil.isInExcludedPackage((PsiMember)object, true)) {
        return;
      }

      if (!(object instanceof PsiClass)) {
        int priority = assignPriority(lookupElement, qualifierType);
        lookupElement = JavaCompletionUtil.highlightIfNeeded(
          qualifierType,
          PrioritizedLookupElement.withPriority(lookupElement, priority),
          object,
          reference
        );
      }

      if (object instanceof PsiMember member
          && (object instanceof PsiMethod || object instanceof PsiField)
          && member.isStatic()) {
        if (lookupElement.getLookupString().equals(member.getName())) {
          staticMembers.put(CompletionUtilCore.getOriginalOrSelf(member), lookupElement);
        }
      }

      PrioritizedLookupElement prio = lookupElement.as(PrioritizedLookupElement.CLASS_CONDITION_KEY);
      if (prio == null || prio.getPriority() == 0) {
        zeroPriority.add(lookupElement);
      }
      else {
        consumer.accept(lookupElement);
      }
    });

    for (LookupElement element : zeroPriority) {
      consumer.accept(element);
    }

    if (qualifier == null) {
      return addStaticMembers(parameters, matcher, staticMembers, consumer);
    }
    return EmptyRunnable.INSTANCE;
  }

  @RequiredReadAction
  private static boolean isLightElementDeclaredDuringCompletion(Object object) {
    if (!(object instanceof LightElement && object instanceof PsiNamedElement)) {
      return false;
    }
    String name = ((PsiNamedElement)object).getName();
    if (name == null) {
      return false;
    }

    return name.contains(CompletionInitializationContext.DUMMY_IDENTIFIER_TRIMMED.trim())
        || name.contains(GrDummyIdentifierProvider.DUMMY_IDENTIFIER_DECAPITALIZED.trim());
  }

  @RequiredReadAction
  private static Runnable addStaticMembers(CompletionParameters parameters,
                                           PrefixMatcher matcher,
                                           Map<PsiModifierListOwner, LookupElement> staticMembers,
                                           Consumer<LookupElement> consumer) {
    StaticMemberProcessor processor = completeStaticMembers(parameters);
    processor.processMembersOfRegisteredClasses(matcher, (member, psiClass) -> {
      if (member instanceof GrAccessorMethod) {
        member = ((GrAccessorMethod)member).getProperty();
      }
      member = CompletionUtilCore.getOriginalOrSelf(member);
      if (staticMembers.containsKey(member)) {
        return;
      }
      String name = member.getName();
      if (name == null || !matcher.prefixMatches(name)) {
        staticMembers.remove(member);
        return;
      }
      JavaGlobalMemberLookupElement element = createGlobalMemberElement(member, psiClass, true);
      staticMembers.put(member, element);
      consumer.accept(element);
    });
    if (parameters.getInvocationCount() >= 2 && StringUtil.isNotEmpty(matcher.getPrefix())) {
      return () -> processor.processStaticMethodsGlobally(matcher, element -> {
        PsiMember member = (PsiMember)element.getObject();
        if (member instanceof GrAccessorMethod) {
          member = ((GrAccessorMethod)member).getProperty();
        }
        member = CompletionUtilCore.getOriginalOrSelf(member);
        if (staticMembers.containsKey(member)) {
          return;
        }
        staticMembers.put(member, element);
        consumer.accept(element);
      });
    }
    return EmptyRunnable.INSTANCE;
  }

  private static void showInfo() {
    CompletionService.getCompletionService().setAdvertisementText(GroovyLocalize.invokeCompletionSecondTimeToShowSkippedMethods().get());
  }

  private static boolean checkForIterator(PsiMethod method) {
    if (!"next".equals(method.getName())) {
      return false;
    }

    PsiClass containingClass = method.getContainingClass();
    if (containingClass == null) {
      return false;
    }
    PsiClass iterator =
      JavaPsiFacade.getInstance(method.getProject()).findClass(CommonClassNames.JAVA_UTIL_ITERATOR, method.getResolveScope());
    return InheritanceUtil.isInheritorOrSelf(containingClass, iterator, true);
  }

  private static int assignPriority(LookupElement lookupElement, PsiType qualifierType) {
    Object object = lookupElement.getObject();
    PsiSubstitutor substitutor = null;
    GroovyResolveResult resolveResult = null;
    if (object instanceof GroovyResolveResult) {
      resolveResult = (GroovyResolveResult)object;
      substitutor = resolveResult.getSubstitutor();
      object = ((GroovyResolveResult)object).getElement();
    }

    // default groovy methods
    if (object instanceof GrGdkMethod && GroovyCompletionUtil.skipDefGroovyMethod((GrGdkMethod)object, substitutor, qualifierType)) {
      return -1;
    }

    // operator methods
    if (object instanceof PsiMethod && PsiUtil.OPERATOR_METHOD_NAMES.contains(((PsiMethod)object).getName()) && !checkForIterator((PsiMethod)object)) {
      return -3;
    }

    // accessors if there is no get, set, is prefix
    if (object instanceof PsiMethod && GroovyPropertyUtils.isSimplePropertyAccessor((PsiMethod)object)) {
      return -1;
    }

    // inaccessible elements
    if (resolveResult != null && !resolveResult.isAccessible()) {
      return -2;
    }
    return 0;
  }

  @RequiredReadAction
  static StaticMemberProcessor completeStaticMembers(CompletionParameters parameters) {
    final PsiElement position = parameters.getPosition();
    final PsiElement originalPosition = parameters.getOriginalPosition();
    StaticMemberProcessor processor = new StaticMemberProcessor(position) {
      @Nonnull
      @Override
      protected LookupElement createLookupElement(@Nonnull PsiMember member, @Nonnull PsiClass containingClass, boolean shouldImport) {
        shouldImport |= originalPosition != null && PsiTreeUtil.isAncestor(containingClass, originalPosition, false);
        return createGlobalMemberElement(member, containingClass, shouldImport);
      }

      @Override
      protected LookupElement createLookupElement(@Nonnull List<PsiMethod> overloads,
                                                  @Nonnull PsiClass containingClass,
                                                  boolean shouldImport) {
        shouldImport |= originalPosition != null && PsiTreeUtil.isAncestor(containingClass, originalPosition, false);
        return new JavaGlobalMemberLookupElement(overloads,
                                                 containingClass,
                                                 QualifiedMethodInsertHandler.INSTANCE,
                                                 StaticImportInsertHandler.INSTANCE,
                                                 shouldImport);
      }

      @Override
      protected boolean isAccessible(PsiMember member) {
        boolean result = super.isAccessible(member);

        if (!result && member instanceof GrField) {
          GrAccessorMethod[] getters = ((GrField)member).getGetters();
          return getters.length > 0 && super.isAccessible(getters[0]);
        }

        return result;
      }
    };
    PsiFile file = position.getContainingFile();
    if (file instanceof GroovyFile) {
      for (GrImportStatement statement : ((GroovyFile)file).getImportStatements()) {
        if (statement.isStatic()) {
          GrCodeReferenceElement importReference = statement.getImportReference();
          if (importReference != null) {
            if (!statement.isOnDemand()) {
              importReference = importReference.getQualifier();
            }
            if (importReference != null) {
              PsiElement target = importReference.resolve();
              if (target instanceof PsiClass) {
                processor.importMembersOf((PsiClass)target);
              }
            }
          }
        }
      }
    }
    return processor;
  }

  static JavaGlobalMemberLookupElement createGlobalMemberElement(PsiMember member, PsiClass containingClass, boolean shouldImport) {
    return new JavaGlobalMemberLookupElement(member,
                                             containingClass,
                                             QualifiedMethodInsertHandler.INSTANCE,
                                             StaticImportInsertHandler.INSTANCE,
                                             shouldImport);
  }

  public static void register(CompletionContributor contributor) {
    contributor.extend(CompletionType.BASIC, PlatformPatterns.psiElement(PsiElement.class), new GrMainCompletionProvider());
  }

  @Override
  @RequiredReadAction
  public void addCompletions(@Nonnull CompletionParameters parameters,
                             ProcessingContext context,
                             @Nonnull CompletionResultSet result) {
    GroovyCompletionData.addGroovyDocKeywords(parameters, result);

    PsiElement position = parameters.getPosition();
    if (PlatformPatterns.psiElement().inside(false, PlatformPatterns.psiElement(PsiComment.class)).accepts(position)) {
      return;
    }

    GroovyCompletionData.addGroovyKeywords(parameters, result);

    addUnfinishedMethodTypeParameters(position, result);

    suggestVariableNames(position, result);

    GrReferenceElement reference = findGroovyReference(position);
    if (reference == null) {
      if (parameters.getInvocationCount() >= 2) {
        result.stopHere();
        addAllClasses(parameters,
                      result.withPrefixMatcher(CompletionUtilCore.findJavaIdentifierPrefix(parameters)),
                      new JavaCompletionSession(result));
      }
      return;
    }

    if (reference.getParent() instanceof GrImportStatement && reference.getQualifier() != null) {
      result.addElement(LookupElementBuilder.create("*"));
    }

    JavaCompletionSession inheritors = new JavaCompletionSession(result);
    if (GroovySmartCompletionContributor.AFTER_NEW.accepts(position)) {
      GroovySmartCompletionContributor.generateInheritorVariants(parameters, result.getPrefixMatcher(), inheritors::addClassItem);
    }

    Runnable addSlowVariants =
      completeReference(parameters, reference, inheritors, result.getPrefixMatcher(), result::addElement);

    if (reference.getQualifier() == null) {
      if (!GroovySmartCompletionContributor.AFTER_NEW.accepts(position)) {
        GroovySmartCompletionContributor.addExpectedClassMembers(parameters, result);
      }

      if (isClassNamePossible(position) && JavaCompletionContributor.mayStartClassName(result)) {
        result.stopHere();
        if (parameters.getInvocationCount() >= 2) {
          addAllClasses(parameters, result, inheritors);
        }
        else {
          JavaCompletionContributor.advertiseSecondCompletion(position.getProject(), result);
        }
      }
    }

    addSlowVariants.run();
  }
}
