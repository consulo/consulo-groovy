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
package org.jetbrains.plugins.groovy.lang.psi.impl;

import com.intellij.java.language.impl.psi.scope.NameHint;
import com.intellij.java.language.psi.JavaPsiFacade;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiType;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.application.Application;
import consulo.application.util.CachedValueProvider;
import consulo.language.ast.ASTNode;
import consulo.language.file.FileViewProvider;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiModificationTracker;
import consulo.language.psi.PsiPackage;
import consulo.language.psi.resolve.PsiScopeProcessor;
import consulo.language.psi.resolve.ResolveState;
import consulo.language.psi.stub.StubElement;
import consulo.language.psi.util.LanguageCachedValueUtil;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.logging.Logger;
import consulo.util.collection.Maps;
import jakarta.annotation.Nonnull;
import jakarta.annotation.Nullable;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.lang.lexer.GroovyTokenTypes;
import org.jetbrains.plugins.groovy.lang.parser.GroovyElementTypes;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFile;
import org.jetbrains.plugins.groovy.lang.psi.GroovyPsiElementFactory;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.GrTopLevelDefinition;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.params.GrParameter;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.GrTypeDefinition;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.typedef.members.GrMember;
import org.jetbrains.plugins.groovy.lang.psi.api.toplevel.GrTopStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.toplevel.imports.GrImportStatement;
import org.jetbrains.plugins.groovy.lang.psi.api.toplevel.packaging.GrPackageDefinition;
import org.jetbrains.plugins.groovy.lang.psi.api.types.GrCodeReferenceElement;
import org.jetbrains.plugins.groovy.lang.psi.impl.synthetic.GrBindingVariable;
import org.jetbrains.plugins.groovy.lang.psi.impl.synthetic.GrLightParameter;
import org.jetbrains.plugins.groovy.lang.psi.impl.synthetic.GroovyScriptClass;
import org.jetbrains.plugins.groovy.lang.psi.stubs.GrFileStub;
import org.jetbrains.plugins.groovy.lang.psi.stubs.GrPackageDefinitionStub;
import org.jetbrains.plugins.groovy.lang.resolve.MethodTypeInferencer;
import org.jetbrains.plugins.groovy.lang.resolve.PackageSkippingProcessor;
import org.jetbrains.plugins.groovy.lang.resolve.ResolveUtil;
import org.jetbrains.plugins.groovy.lang.resolve.processors.ClassHint;

import java.util.concurrent.ConcurrentMap;

/**
 * Implements all abstractions related to Groovy file
 *
 * @author ilyas
 */
public class GroovyFileImpl extends GroovyFileBaseImpl implements GroovyFile {
    private static final Logger LOG = Logger.getInstance(GroovyFileImpl.class);

    private static final String SYNTHETIC_PARAMETER_NAME = "args";

    private static final CachedValueProvider<ConcurrentMap<String, GrBindingVariable>> BINDING_PROVIDER = new CachedValueProvider<>() {
        @Nullable
        @Override
        public Result<ConcurrentMap<String, GrBindingVariable>> compute() {
            ConcurrentMap<String, GrBindingVariable> map = Maps.newConcurrentHashMap();
            return Result.create(map, PsiModificationTracker.MODIFICATION_COUNT);
        }
    };

    private volatile Boolean myScript;
    private volatile GroovyScriptClass myScriptClass;
    private volatile GrParameter mySyntheticArgsParameter = null;
    private volatile PsiElement myContext;

    public GroovyFileImpl(FileViewProvider viewProvider) {
        super(viewProvider, GroovyLanguage.INSTANCE);
    }

    @Override
    @Nonnull
    @RequiredReadAction
    public String getPackageName() {
        GrPackageDefinition packageDef = getPackageDefinition();
        if (packageDef != null) {
            String name = packageDef.getPackageName();
            if (name != null) {
                return name;
            }
        }
        return "";
    }

    @Override
    @RequiredReadAction
    public GrPackageDefinition getPackageDefinition() {
        StubElement<?> stub = getStub();
        if (stub != null) {
            for (StubElement element : stub.getChildrenStubs()) {
                if (element instanceof GrPackageDefinitionStub packageDefStub) {
                    return packageDefStub.getPsi();
                }
            }
            return null;
        }

        ASTNode node = calcTreeElement().findChildByType(GroovyElementTypes.PACKAGE_DEFINITION);
        return node != null ? (GrPackageDefinition) node.getPsi() : null;
    }

    private GrParameter getSyntheticArgsParameter() {
        GrParameter parameter = mySyntheticArgsParameter;
        if (parameter == null) {
            PsiType psiType = JavaPsiFacade.getElementFactory(getProject())
                .createTypeFromText("java.lang.String[]", this);
            parameter = new GrLightParameter(SYNTHETIC_PARAMETER_NAME, psiType, this);
            mySyntheticArgsParameter = parameter;
        }
        return parameter;
    }

    @Override
    @RequiredReadAction
    public boolean processDeclarations(
        @Nonnull PsiScopeProcessor processor,
        @Nonnull ResolveState state,
        @Nullable PsiElement lastParent,
        @Nonnull PsiElement place
    ) {
        ClassHint classHint = processor.getHint(ClassHint.KEY);

        if (myContext != null) {
            if (ResolveUtil.shouldProcessProperties(classHint)) {
                if (!processChildrenScopes(processor, state, lastParent, place)) {
                    return false;
                }
            }
            return true;
        }

        boolean processClasses = ResolveUtil.shouldProcessClasses(classHint);

        GroovyScriptClass scriptClass = getScriptClass();
        if (scriptClass != null && scriptClass.getName() != null) {

            if (!(lastParent instanceof GrTypeDefinition)) {
                if (!scriptClass.processDeclarations(processor, state, lastParent, place)) {
                    return false;
                }
            }

            if (processClasses) {
                if (!ResolveUtil.processElement(processor, scriptClass, state)) {
                    return false;
                }
            }
        }

        if (processClasses) {
            for (GrTypeDefinition definition : getTypeDefinitions()) {
                if (!ResolveUtil.processElement(processor, definition, state)) {
                    return false;
                }
            }
        }

        if (ResolveUtil.shouldProcessProperties(classHint)) {
            if (!processChildrenScopes(processor, state, lastParent, place)) {
                return false;
            }
        }

        GrImportStatement[] importStatements = getImportStatements();
        if (!processImports(processor, state, lastParent, place, importStatements, false)) {
            return false;
        }
        if (!processDeclarationsInPackage(processor, state, lastParent, place)) {
            return false;
        }
        if (!processImports(processor, state, lastParent, place, importStatements, true)) {
            return false;
        }
        if (!GroovyImportHelper.processImplicitImports(processor, state, lastParent, place, this)) {
            return false;
        }

        if (ResolveUtil.shouldProcessPackages(classHint)) {

            NameHint nameHint = processor.getHint(NameHint.KEY);
            String expectedName = nameHint != null ? nameHint.getName(state) : null;

            JavaPsiFacade facade = JavaPsiFacade.getInstance(getProject());
            if (expectedName != null) {
                PsiPackage pkg = facade.findPackage(expectedName);
                if (pkg != null && !processor.execute(pkg, state)) {
                    return false;
                }
            }
            else {
                PsiPackage defaultPackage = facade.findPackage("");
                if (defaultPackage != null) {
                    for (PsiPackage subPackage : defaultPackage.getSubPackages(getResolveScope())) {
                        if (!ResolveUtil.processElement(processor, subPackage, state)) {
                            return false;
                        }
                    }
                }
            }
        }

        if (ResolveUtil.shouldProcessProperties(classHint)) {
            if (lastParent != null && !(lastParent instanceof GrTypeDefinition) && scriptClass != null) {
                if (!ResolveUtil.processElement(processor, getSyntheticArgsParameter(), state)) {
                    return false;
                }
            }

            if (isInScriptBody(lastParent, place)) {
                if (!processBindings(processor, state, place)) {
                    return false;
                }
            }
        }

        return true;
    }

    @RequiredReadAction
    private boolean isInScriptBody(PsiElement lastParent, PsiElement place) {
        return isScript()
            && !(lastParent instanceof GrTypeDefinition)
            && PsiTreeUtil.getParentOfType(place, GrTypeDefinition.class, false) == null;
    }

    protected boolean processImports(
        PsiScopeProcessor processor,
        @Nonnull ResolveState state,
        @Nullable PsiElement lastParent,
        @Nonnull PsiElement place,
        @Nonnull GrImportStatement[] importStatements,
        boolean onDemand
    ) {
        return GroovyImportHelper.processImports(state, lastParent, place, processor, importStatements, onDemand);
    }

    private boolean processBindings(
        @Nonnull PsiScopeProcessor processor,
        @Nonnull ResolveState state,
        PsiElement place
    ) {
        if (!isPhysical()) {
            return true;
        }

        NameHint nameHint = processor.getHint(NameHint.KEY);
        if (nameHint == null) {
            return true;
        }

        String name = nameHint.getName(state);
        if (name == null) {
            return true;
        }

        ClassHint classHint = processor.getHint(ClassHint.KEY);
        if (classHint != null && !classHint.shouldProcess(ClassHint.ResolveKind.PROPERTY)) {
            return true;
        }


        ConcurrentMap<String, GrBindingVariable> bindings = getBindings();

        GrBindingVariable variable = bindings.get(name);
        if (variable == null) {
            variable = Maps.cacheOrGet(bindings, name, new GrBindingVariable(this, name, null));
        }
        variable.updateWriteAccessIfNeeded(place);

        return !variable.hasWriteAccess() || processor.execute(variable, state);
    }

    @Nonnull
    private ConcurrentMap<String, GrBindingVariable> getBindings() {
        return LanguageCachedValueUtil.getCachedValue(this, BINDING_PROVIDER);
    }

    @Override
    @RequiredReadAction
    public boolean isTopControlFlowOwner() {
        return true;
    }

    @RequiredReadAction
    private boolean processDeclarationsInPackage(
        @Nonnull PsiScopeProcessor processor,
        @Nonnull ResolveState state,
        @Nullable PsiElement lastParent,
        @Nonnull PsiElement place
    ) {
        if (ResolveUtil.shouldProcessClasses(processor.getHint(ClassHint.KEY))) {
            PsiPackage aPackage = JavaPsiFacade.getInstance(getProject()).findPackage(getPackageName());
            if (aPackage != null) {
                return aPackage.processDeclarations(new PackageSkippingProcessor(processor), state, lastParent, place);
            }
        }
        return true;
    }

    @RequiredReadAction
    private boolean processChildrenScopes(
        @Nonnull PsiScopeProcessor processor,
        @Nonnull ResolveState state,
        @Nullable PsiElement lastParent,
        @Nonnull PsiElement place
    ) {
        StubElement<?> stub = getStub();
        if (stub != null) {
            return true; // only local usages are traversed here. Having a stub means the clients are outside and
            // won't see our variables
        }

        PsiElement run = lastParent == null ? getLastChild() : lastParent.getPrevSibling();
        while (run != null) {
            if (shouldProcess(lastParent, run) && !run.processDeclarations(processor, state, null, place)) {
                return false;
            }
            run = run.getPrevSibling();
        }

        return true;
    }

    private static boolean shouldProcess(@Nullable PsiElement lastParent, @Nonnull PsiElement run) {
        return !(run instanceof GrTopLevelDefinition || run instanceof GrImportStatement || lastParent instanceof
            GrMember);
    }

    @Override
    @RequiredReadAction
    public GrImportStatement[] getImportStatements() {
        StubElement<?> stub = getStub();
        if (stub != null) {
            return stub.getChildrenByType(GroovyElementTypes.IMPORT_STATEMENT, GrImportStatement.ARRAY_FACTORY);
        }

        return calcTreeElement().getChildrenAsPsiElements(
            GroovyElementTypes.IMPORT_STATEMENT,
            GrImportStatement.ARRAY_FACTORY
        );
    }

    @Override
    public GrImportStatement addImportForClass(@Nonnull PsiClass aClass) {
        try {
            // Calculating position
            GroovyPsiElementFactory factory = GroovyPsiElementFactory.getInstance(getProject());

            String qname = aClass.getQualifiedName();
            if (qname != null) {
                GrImportStatement importStatement = factory.createImportStatementFromText(qname, false, false, null);
                return addImport(importStatement);
            }
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
        }
        return null;
    }


    @Nonnull
    @Override
    public GrImportStatement addImport(@Nonnull GrImportStatement statement) throws IncorrectOperationException {
        return GroovyCodeStyleManager.getInstance(getProject()).addImport(this, statement);
    }

    @Override
    @RequiredReadAction
    public boolean isScript() {
        if (getStub() instanceof GrFileStub fileStub) {
            return fileStub.isScript();
        }

        Boolean isScript = myScript;
        if (isScript == null) {
            isScript = checkIsScript();
            myScript = isScript;
        }
        return isScript;
    }

    @RequiredReadAction
    private boolean checkIsScript() {
        GrTopStatement[] topStatements = findChildrenByClass(GrTopStatement.class);
        boolean hasClassDefinitions = false;
        boolean hasTopStatements = false;
        for (GrTopStatement st : topStatements) {
            if (st instanceof GrTypeDefinition) {
                hasClassDefinitions = true;
            }
            else if (!(st instanceof GrImportStatement || st instanceof GrPackageDefinition)) {
                hasTopStatements = true;
                break;
            }
        }
        return hasTopStatements || !hasClassDefinitions;
    }

    @Override
    @RequiredReadAction
    public void subtreeChanged() {
        myScript = null;
        super.subtreeChanged();
    }

    @Override
    @RequiredReadAction
    public GroovyScriptClass getScriptClass() {
        if (!isScript()) {
            return null;
        }

        GroovyScriptClass aClass = myScriptClass;
        if (aClass == null) {
            aClass = new GroovyScriptClass(this);
            myScriptClass = aClass;
        }

        return aClass;
    }

    @Override
    @RequiredWriteAction
    public void setPackageName(String packageName) {
        ASTNode fileNode = getNode();
        GrPackageDefinition currentPackage = getPackageDefinition();
        if (packageName == null || packageName.isEmpty()) {
            if (currentPackage != null) {
                ASTNode currNode = currentPackage.getNode();
                fileNode.removeChild(currNode);
            }
            return;
        }

        GroovyPsiElementFactory factory = GroovyPsiElementFactory.getInstance(getProject());
        GrPackageDefinition newPackage = (GrPackageDefinition) factory.createTopElementFromText("package " +
            packageName);

        if (currentPackage != null) {
            GrCodeReferenceElement packageReference = currentPackage.getPackageReference();
            if (packageReference != null) {
                GrCodeReferenceElement ref = newPackage.getPackageReference();
                if (ref != null) {
                    packageReference.replace(ref);
                }
                return;
            }
        }

        ASTNode newNode = newPackage.getNode();
        if (currentPackage != null) {
            ASTNode currNode = currentPackage.getNode();
            fileNode.replaceChild(currNode, newNode);
        }
        else {
            ASTNode anchor = fileNode.getFirstChildNode();
            if (anchor != null && anchor.getElementType() == GroovyTokenTypes.mSH_COMMENT) {
                anchor = anchor.getTreeNext();
                fileNode.addLeaf(GroovyTokenTypes.mNLS, "\n", anchor);
            }
            fileNode.addChild(newNode, anchor);
            if (anchor != null && !anchor.getText().startsWith("\n\n")) {
                fileNode.addLeaf(GroovyTokenTypes.mNLS, "\n", anchor);
            }
        }
    }

    @Nullable
    @Override
    @RequiredWriteAction
    public GrPackageDefinition setPackage(@Nullable GrPackageDefinition newPackage) {
        GrPackageDefinition oldPackage = getPackageDefinition();
        if (oldPackage == null) {
            if (newPackage != null) {
                GrPackageDefinition result = (GrPackageDefinition) addAfter(newPackage, null);
                getNode().addLeaf(GroovyTokenTypes.mNLS, "\n", result.getNode().getTreeNext());
                return result;
            }
        }
        else if (newPackage != null) {
            return (GrPackageDefinition) oldPackage.replace(newPackage);
        }
        else {
            oldPackage.delete();
        }
        return null;
    }

    @Override
    public PsiType getInferredScriptReturnType() {
        return LanguageCachedValueUtil.getCachedValue(this, () -> CachedValueProvider.Result.create(GroovyPsiManager.inferType(
            GroovyFileImpl.this,
            new MethodTypeInferencer(GroovyFileImpl.this)
        ), PsiModificationTracker.MODIFICATION_COUNT));
    }

    @Override
    public void clearCaches() {
        super.clearCaches();
        myScriptClass = null;
        mySyntheticArgsParameter = null;
    }

    @Override
    @RequiredReadAction
    public PsiElement getContext() {
        return myContext != null && myContext.isValid() ? myContext : super.getContext();
    }

    @Override
    @RequiredReadAction
    @SuppressWarnings({"CloneDoesntDeclareCloneNotSupportedException"})
    protected GroovyFileImpl clone() {
        GroovyFileImpl clone = (GroovyFileImpl) super.clone();
        clone.myContext = myContext;
        return clone;
    }

    public void setContext(PsiElement context) {
        if (context != null) {
            myContext = context;
        }
    }

    public void setContextNullable(PsiElement context) {
        myContext = context;
    }

    @Override
    @Nonnull
    @RequiredReadAction
    public PsiClass[] getClasses() {
        PsiClass[] declaredDefs = super.getClasses();
        if (!isScript()) {
            return declaredDefs;
        }
        PsiClass scriptClass = getScriptClass();
        PsiClass[] result = new PsiClass[declaredDefs.length + 1];
        result[result.length - 1] = scriptClass;
        System.arraycopy(declaredDefs, 0, result, 0, declaredDefs.length);
        return result;
    }

    @Override
    @RequiredReadAction
    public PsiElement getOriginalElement() {
        PsiClass scriptClass = getScriptClass();
        if (scriptClass != null) {
            PsiElement originalElement = scriptClass.getOriginalElement();
            if (originalElement != scriptClass && originalElement != null) {
                return originalElement.getContainingFile();
            }
        }
        return this;
    }

    @Override
    @RequiredReadAction
    public String toString() {
        if (Application.get().isUnitTestMode()) {
            return super.toString();
        }
        return "GroovyFileImpl:" + getName();
    }
}

