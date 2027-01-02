/*
 * Copyright 2000-2013 JetBrains s.r.o.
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
package org.jetbrains.plugins.groovy.impl.intentions.style.parameterToEntry;

import com.intellij.java.indexing.search.searches.MethodReferencesSearch;
import com.intellij.java.language.psi.*;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.application.progress.ProgressIndicator;
import consulo.application.progress.ProgressManager;
import consulo.application.progress.Task;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.editor.refactoring.ui.ConflictsDialogDescriptor;
import consulo.language.editor.refactoring.util.CommonRefactoringUtil;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiReference;
import consulo.language.psi.scope.GlobalSearchScope;
import consulo.language.psi.search.ReferencesSearch;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.project.Project;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.undoRedo.CommandProcessor;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.MultiMap;
import consulo.util.lang.StringUtil;
import consulo.util.lang.ref.SimpleReference;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyValidationUtil;
import org.jetbrains.plugins.groovy.lang.psi.GrNamedElement;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFileBase;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.GroovyResolveResult;
import org.jetbrains.plugins.groovy.lang.psi.api.signatures.GrClosureSignature;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrField;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrParameterListOwner;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrVariable;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.arguments.GrArgumentList;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.arguments.GrNamedArgument;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.blocks.GrClosableBlock;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrCall;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameter;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameterList;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrAccessorMethod;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMethod;
import org.jetbrains.plugins.groovy.lang.psi.impl.GrMapType;
import org.jetbrains.plugins.groovy.lang.psi.impl.signatures.GrClosureSignatureUtil;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.typedef.members.GrMethodImpl;
import org.jetbrains.plugins.groovy.lang.psi.util.GroovyPropertyUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

import static org.jetbrains.plugins.groovy.impl.intentions.style.parameterToEntry.ConvertParameterToMapEntryIntention.FIRST_PARAMETER_KIND.*;

/**
 * @author ilyas
 */
public class ConvertParameterToMapEntryIntention extends Intention {
    private static final Logger LOG = Logger.getInstance(ConvertParameterToMapEntryIntention.class);
    private static final String CLOSURE_CAPTION = "closure";
    private static final String CLOSURE_CAPTION_CAP = "Closure";
    private static final String METHOD_CAPTION = "method";
    private static final String METHOD_CAPTION_CAP = "Method";
    private static final LocalizeValue REFACTORING_NAME = LocalizeValue.localizeTODO("Convert Parameter to Map Entry");
    private static final String MAP_TYPE_TEXT = "Map";

    @Override
    public String getId() {
        return "groovy.ConvertParameterToMapEntryIntention";
    }

    @Override
    public Language getLanguage() {
        return GroovyLanguage.INSTANCE;
    }

    @Override
    public LocalizeValue[] getGroupPath() {
        return new LocalizeValue[]{GroovyIntentionLocalize.intentionGroupGroovyStyle()};
    }

    @Override
    public LocalizeValue getDescription() {
        return GroovyIntentionLocalize.intentionConvertParameterToMapEntryDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionConvertParameterToMapEntryBefore(),
            GroovyIntentionLocalize.intentionConvertParameterToMapEntryAfter()
        ));
    }

    private static final String[] MY_POSSIBLE_NAMES = new String[]{"attrs", "args", "params", "map"};

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.convertParameterToMapEntryIntentionName();
    }

    @Override
    @RequiredUIAccess
    protected void processIntention(@Nonnull final PsiElement element, final Project project, Editor editor)
        throws IncorrectOperationException {
        // Method or closure to be refactored
        final GrParameterListOwner owner = PsiTreeUtil.getParentOfType(element, GrParameterListOwner.class);
        final Collection<PsiElement> occurrences = new ArrayList<>();
        // Find all referenced expressions
        boolean success = collectOwnerOccurrences(project, owner, occurrences);
        if (!success) {
            return;
        }
        // Checking for Groovy files only
        final boolean isClosure = owner instanceof GrClosableBlock;
        if (!checkOwnerOccurrences(project, occurrences, isClosure)) {
            return;
        }

        // To add or not to add new parameter for map entries
        final GrParameter firstParam = getFirstParameter(owner);

        switch (analyzeForNamedArguments(owner, occurrences)) {
            case ERROR: {
                GrNamedElement namedElement = getReferencedElement(owner);
                LOG.assertTrue(namedElement != null);
                LocalizeValue msg = GroovyIntentionLocalize.wrongFirstParameterType(
                    isClosure ? CLOSURE_CAPTION_CAP : METHOD_CAPTION_CAP,
                    namedElement.getName(),
                    firstParam.getName()
                );
                showErrorMessage(msg, project);
                return;
            }
            case MUST_BE_MAP: {
                if (firstParam == getAppropriateParameter(element)) {
                    LocalizeValue msg = GroovyIntentionLocalize.convertCannotItself();
                    showErrorMessage(msg, project);
                    return;
                }
                performRefactoring(element, owner, occurrences, false, null, false);
                break;
            }
            case IS_NOT_MAP: {
                if (!Application.get().isUnitTestMode()) {
                    final String[] possibleNames = generateValidNames(MY_POSSIBLE_NAMES, firstParam);

                    Application.get().invokeLater(new Runnable() {
                        @Override
                        public void run() {
                            GroovyMapParameterDialog dialog = new GroovyMapParameterDialog(project, possibleNames, true) {
                                @Override
                                @RequiredUIAccess
                                protected void doOKAction() {
                                    String name = getEnteredName();
                                    MultiMap<PsiElement, LocalizeValue> conflicts = new MultiMap<>();
                                    assert name != null;
                                    GroovyValidationUtil.validateNewParameterName(firstParam, conflicts, name);
                                    if (isClosure) {
                                        findClosureConflictUsages(conflicts, occurrences);
                                    }
                                    boolean createNewFirst = createNewFirst();
                                    boolean specifyType = specifyTypeExplicitly();
                                    reportConflicts(conflicts, project).whenComplete((ok, error) -> {
                                        if (Boolean.TRUE.equals(ok)) {
                                            performRefactoring(element, owner, occurrences, createNewFirst, name, specifyType);
                                        }
                                    });
                                    super.doOKAction();
                                }
                            };
                            dialog.show();
                        }
                    });
                }
                else {
                    //todo add statistics manager
                    performRefactoring(element, owner, occurrences, true,
                        (new GroovyValidationUtil.ParameterNameSuggester("attrs", firstParam)).generateName(), true
                    );
                }
                break;
            }
        }
    }

    private static void findClosureConflictUsages(
        MultiMap<PsiElement, LocalizeValue> conflicts,
        Collection<PsiElement> occurrences
    ) {
        for (PsiElement occurrence : occurrences) {
            PsiElement origin = occurrence;
            while (occurrence instanceof GrReferenceExpression) {
                occurrence = occurrence.getParent();
            }
            if (occurrence instanceof GrArgumentList) {
                conflicts.putValue(origin, GroovyIntentionLocalize.closureUsedAsVariable());
            }
        }
    }

    private static String[] generateValidNames(String[] names, GrParameter param) {
        return ContainerUtil.map2Array(
            names,
            String.class,
            s -> (new GroovyValidationUtil.ParameterNameSuggester(s, param)).generateName()
        );
    }

    @RequiredUIAccess
    private static void performRefactoring(
        PsiElement element,
        GrParameterListOwner owner,
        Collection<PsiElement> occurrences,
        boolean createNewFirstParam,
        @Nullable String mapParamName,
        boolean specifyMapType
    ) {
        GrParameter param = getAppropriateParameter(element);
        assert param != null;
        String paramName = param.getName();
        String mapName = createNewFirstParam ? mapParamName : getFirstParameter(owner).getName();

        Project project = element.getProject();
        @RequiredWriteAction
        Runnable runnable = () -> {
            GroovyPsiElementFactory factory = GroovyPsiElementFactory.getInstance(project);

            GrParameterList list = owner.getParameterList();
            assert list != null;
            int index = list.getParameterNumber(param);
            if (!createNewFirstParam && index <= 0) { // bad undo
                return;
            }

            //Remove old arguments from occurrences
            //final List<GrCall> calls = getCallOccurrences(occurrences);
            try {
                for (PsiElement occurrence : occurrences) {
                    GrReferenceExpression refExpr = null;
                    GroovyResolveResult resolveResult = null;
                    boolean isExplicitGetterCall = false;
                    if (occurrence instanceof GrReferenceExpression) {
                        PsiElement parent = occurrence.getParent();
                        if (parent instanceof GrCall) {
                            refExpr = (GrReferenceExpression) occurrence;
                            resolveResult = refExpr.advancedResolve();
                            PsiElement resolved = resolveResult.getElement();
                            if (resolved instanceof PsiMethod method
                                && GroovyPropertyUtils.isSimplePropertyGetter(method)
                                //check for explicit getter call
                                && method.getName().equals(refExpr.getReferenceName())) {
                                isExplicitGetterCall = true;
                            }
                        }
                        else if (parent instanceof GrReferenceExpression) {
                            resolveResult = ((GrReferenceExpression) parent).advancedResolve();
                            PsiElement resolved = resolveResult.getElement();
                            if (resolved instanceof PsiMethod && "call".equals(((PsiMethod) resolved).getName())) {
                                refExpr = (GrReferenceExpression) parent;
                            }
                        }
                    }
                    if (refExpr == null) {
                        continue;
                    }
                    GrClosureSignature signature = generateSignature(owner, refExpr);
                    if (signature == null) {
                        continue;
                    }
                    GrCall call;
                    if (isExplicitGetterCall) {
                        PsiElement parent = refExpr.getParent();
                        LOG.assertTrue(parent instanceof GrCall);
                        parent = parent.getParent();
                        if (parent instanceof GrReferenceExpression && "call".equals(((GrReferenceExpression) parent).getReferenceName())) {
                            parent = parent.getParent();
                        }
                        if (parent instanceof GrCall) {
                            call = (GrCall) parent;
                        }
                        else {
                            continue;
                        }
                    }
                    else {
                        call = (GrCall) refExpr.getParent();
                    }

                    if (resolveResult.isInvokedOnProperty()) {
                        PsiElement parent = call.getParent();
                        if (parent instanceof GrCall) {
                            call = (GrCall) parent;
                        }
                        else if (parent instanceof GrReferenceExpression && parent.getParent() instanceof GrCall) {
                            PsiElement resolved = ((GrReferenceExpression) parent).resolve();
                            if (resolved instanceof PsiMethod && "call".equals(((PsiMethod) resolved).getName())) {
                                call = (GrCall) parent.getParent();
                            }
                            else {
                                continue;
                            }
                        }
                    }

                    GrClosureSignatureUtil.ArgInfo<PsiElement>[] argInfos =
                        GrClosureSignatureUtil.mapParametersToArguments(signature, call);
                    if (argInfos == null) {
                        continue;
                    }
                    GrClosureSignatureUtil.ArgInfo<PsiElement> argInfo = argInfos[index];

                    GrNamedArgument namedArg;
                    if (argInfo.isMultiArg) {
                        if (argInfo.args.size() == 0) {
                            continue;
                        }
                        String arg = "[" + StringUtil.join(ContainerUtil.map(argInfo.args, element1 -> element1.getText()), ", ") + "]";
                        for (PsiElement psiElement : argInfo.args) {
                            psiElement.delete();
                        }
                        namedArg = factory.createNamedArgument(paramName, factory.createExpressionFromText(arg));
                    }
                    else {
                        if (argInfo.args.size() == 0) {
                            continue;
                        }
                        PsiElement argument = argInfo.args.iterator().next();
                        assert argument instanceof GrExpression;
                        namedArg = factory.createNamedArgument(paramName, (GrExpression) argument);
                        argument.delete();
                    }
                    call.addNamedArgument(namedArg);
                }
            }
            catch (IncorrectOperationException e) {
                LOG.error(e);
            }

            //Replace of occurrences of old parameter in closure/method
            Collection<PsiReference> references = ReferencesSearch.search(param).findAll();
            for (PsiReference ref : references) {
                PsiElement elt = ref.getElement();
                if (elt instanceof GrReferenceExpression) {
                    GrReferenceExpression expr = (GrReferenceExpression) elt;
                    GrExpression newExpr = factory.createExpressionFromText(mapName + "." + paramName);
                    expr.replaceWithExpression(newExpr, true);
                }
            }

            //Add new map parameter to closure/method if it's necessary
            if (createNewFirstParam) {
                try {
                    GrParameter newParam = factory.createParameter(mapName, specifyMapType ? MAP_TYPE_TEXT : "", null);
                    list.addAfter(newParam, null);
                }
                catch (IncorrectOperationException e) {
                    LOG.error(e);
                }
            }

            //Eliminate obsolete parameter from parameter list
            param.delete();
        };

        CommandProcessor.getInstance().newCommand()
            .project(project)
            .name(REFACTORING_NAME)
            .inWriteAction()
            .run(runnable);
    }

    @Nullable
    @RequiredReadAction
    private static GrParameter getAppropriateParameter(PsiElement element) {
        if (element instanceof GrParameter param) {
            return param;
        }
        if (element instanceof GrReferenceExpression expr) {
            PsiElement resolved = expr.resolve();
            LOG.assertTrue(resolved instanceof GrParameter);
            return ((GrParameter) resolved);
        }
        LOG.error("Selected expression is not resolved to method/closure parameter");
        return null;
    }

    @Nullable
    private static GrClosureSignature generateSignature(GrParameterListOwner owner, GrReferenceExpression refExpr) {
        if (owner instanceof PsiMethod) {
            GroovyResolveResult resolveResult = refExpr.advancedResolve();
            PsiSubstitutor substitutor = resolveResult.getSubstitutor();
            return GrClosureSignatureUtil.createSignature((PsiMethod) owner, substitutor);
        }
        else if (owner instanceof GrClosableBlock) {
            return GrClosureSignatureUtil.createSignature((GrClosableBlock) owner);
        }
        return null;
    }

    /**
     * @param owner       Method or closure
     * @param occurrences references to owner
     * @return true if there we use owner's first parameter as map, false if we need to add ne one as fist map
     */
    private static FIRST_PARAMETER_KIND analyzeForNamedArguments(GrParameterListOwner owner, Collection<PsiElement> occurrences) {
        boolean thereAreNamedArguments = false;
        for (PsiElement occurrence : occurrences) {
            if (occurrence instanceof GrReferenceExpression && occurrence.getParent() instanceof GrCall) {
                GrCall call = (GrCall) occurrence.getParent();
                GrArgumentList args = call.getArgumentList();
                if (args != null && args.getNamedArguments().length > 0) {
                    thereAreNamedArguments = true;
                }
            }
            if (thereAreNamedArguments) {
                break;
            }
        }
        if (thereAreNamedArguments) {
            if (firstOwnerParameterMustBeMap(owner)) {
                return MUST_BE_MAP;
            }
            return ERROR;
        }
        return IS_NOT_MAP;
    }

    private static boolean firstOwnerParameterMustBeMap(GrParameterListOwner owner) {
        GrParameter first = getFirstParameter(owner);
        PsiType type = first.getTypeGroovy();
        PsiClassType mapType = GrMapType.create(GlobalSearchScope.allScope(owner.getProject()));
        // First parameter may be used as map
        return type == null || type.isConvertibleFrom(mapType);
    }

    @Nonnull
    private static GrParameter getFirstParameter(GrParameterListOwner owner) {
        GrParameter[] params = owner.getParameters();
        LOG.assertTrue(params.length > 0);
        return params[0];
    }

    protected enum FIRST_PARAMETER_KIND {
        IS_NOT_MAP,
        MUST_BE_MAP,
        ERROR
    }

    @Nullable
    private static GrNamedElement getReferencedElement(GrParameterListOwner owner) {
        if (owner instanceof GrMethodImpl) {
            return ((GrMethodImpl) owner);
        }
        if (owner instanceof GrClosableBlock
            && owner.getParent() instanceof GrVariable variable
            && variable.getInitializerGroovy() == owner) {
            return variable;
        }
        return null;
    }

    @RequiredUIAccess
    private static boolean checkOwnerOccurrences(Project project, Collection<PsiElement> occurrences, boolean isClosure) {
        boolean result = true;
        StringBuilder msg = new StringBuilder();
        msg.append(GroovyIntentionLocalize.conversionNotAllowedInNonGroovyFiles(isClosure ? CLOSURE_CAPTION : METHOD_CAPTION));
        for (PsiElement element : occurrences) {
            PsiFile file = element.getContainingFile();
            if (!(file instanceof GroovyFileBase)) {
                result = false;
                msg.append("\n").append(file.getName());
            }
        }
        if (!result) {
            showErrorMessage(LocalizeValue.localizeTODO(msg.toString()), project);
            return false;
        }
        return true;
    }

    private static boolean collectOwnerOccurrences(
        final Project project,
        final GrParameterListOwner owner,
        final Collection<PsiElement> occurrences
    ) {
        final PsiElement namedElem = getReferencedElement(owner);
        if (namedElem == null) {
            return true;
        }
        final SimpleReference<Boolean> result = new SimpleReference<>(true);
        Task task = new Task.Modal(
            project,
            GroovyIntentionLocalize.findMethodRoClosureUsages0(owner instanceof GrClosableBlock ? CLOSURE_CAPTION : METHOD_CAPTION),
            true
        ) {
            @Override
            @RequiredReadAction
            public void run(@Nonnull ProgressIndicator indicator) {
                GlobalSearchScope projectScope = GlobalSearchScope.projectScope((Project) getProject());
                Collection<PsiReference> references = Collections.synchronizedSet(new HashSet<PsiReference>());
                Predicate<PsiReference> consumer = psiReference -> {
                    references.add(psiReference);
                    return true;
                };
                ReferencesSearch.search(namedElem, projectScope).forEach(consumer);
                if (namedElem instanceof GrField field && field.isProperty()) {
                    GrAccessorMethod[] getters = field.getGetters();
                    for (GrAccessorMethod getter : getters) {
                        MethodReferencesSearch.search(getter).forEach(consumer);
                    }
                }
                for (PsiReference reference : references) {
                    PsiElement element = reference.getElement();
                    if (element != null) {
                        occurrences.add(element);
                    }
                }
            }

            @Override
            @RequiredUIAccess
            public void onCancel() {
                result.set(false);
            }

            @Override
            @RequiredUIAccess
            public void onSuccess() {
                result.set(true);
            }
        };
        ProgressManager.getInstance().run(task);
        return result.get();
    }

    @Nonnull
    @Override
    protected PsiElementPredicate getElementPredicate() {
        return new MyPsiElementPredicate();
    }

    private static class MyPsiElementPredicate implements PsiElementPredicate {
        @Override
        @RequiredReadAction
        public boolean satisfiedBy(PsiElement element) {
            GrParameter parameter = null;
            if (element instanceof GrParameter) {
                parameter = (GrParameter) element;
            }
            else if (element instanceof GrReferenceExpression) {
                GrReferenceExpression expr = (GrReferenceExpression) element;
                if (expr.getQualifierExpression() != null) {
                    return false;
                }
                PsiElement resolved = expr.resolve();
                if (resolved instanceof GrParameter) {
                    parameter = (GrParameter) resolved;
                }
            }
            if (parameter == null) {
                return false;
            }
            if (parameter.isOptional()) {
                return false;
            }

            GrParameterListOwner owner = PsiTreeUtil.getParentOfType(element, GrParameterListOwner.class);
            if (!(owner instanceof GrClosableBlock || owner instanceof GrMethod)) {
                return false;
            }
            return checkForMapParameters(owner);
        }
    }

    private static boolean checkForMapParameters(GrParameterListOwner owner) {
        GrParameter[] parameters = owner.getParameters();
        if (parameters.length != 1) {
            return true;
        }

        GrParameter parameter = parameters[0];
        PsiType type = parameter.getTypeGroovy();
        if (!(type instanceof PsiClassType)) {
            return true;
        }

        PsiClass psiClass = ((PsiClassType) type).resolve();
        return psiClass == null || !CommonClassNames.JAVA_UTIL_MAP.equals(psiClass.getQualifiedName());
    }

    @RequiredUIAccess
    private static void showErrorMessage(@Nonnull LocalizeValue message, Project project) {
        CommonRefactoringUtil.showErrorMessage(REFACTORING_NAME, message, null, project);
    }

    @RequiredUIAccess
    private static CompletableFuture<Boolean> reportConflicts(MultiMap<PsiElement, LocalizeValue> conflicts, Project project) {
        if (conflicts.isEmpty()) {
            return CompletableFuture.completedFuture(Boolean.TRUE);
        }
        return new ConflictsDialogDescriptor(project, conflicts).showAsync();
    }

    @Nonnull
    @Override
    @RequiredReadAction
    protected IntentionPreviewInfo generatePreview(IntentionContext previewContext) {
        return IntentionPreviewInfo.EMPTY;
    }
}
