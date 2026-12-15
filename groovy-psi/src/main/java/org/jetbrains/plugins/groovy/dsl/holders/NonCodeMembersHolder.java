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
package org.jetbrains.plugins.groovy.dsl.holders;

import com.intellij.java.language.psi.*;
import consulo.application.util.CachedValueProvider;
import consulo.application.util.CachedValuesManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.psi.PsiManager;
import consulo.language.psi.PsiModificationTracker;
import consulo.language.psi.resolve.PsiScopeProcessor;
import consulo.language.psi.resolve.ResolveState;
import consulo.util.collection.Maps;
import consulo.util.dataholder.Key;
import org.jetbrains.plugins.groovy.dsl.CustomMembersGenerator;
import org.jetbrains.plugins.groovy.dsl.GroovyClassDescriptor;
import org.jetbrains.plugins.groovy.extensions.NamedArgumentDescriptor;
import org.jetbrains.plugins.groovy.lang.completion.closureParameters.ClosureDescriptor;
import org.jetbrains.plugins.groovy.lang.psi.impl.synthetic.GrLightMethodBuilder;
import org.jetbrains.plugins.groovy.lang.psi.impl.synthetic.GrLightVariable;

import jakarta.annotation.Nullable;

import java.util.*;

/**
 * @author peter
 */
public class NonCodeMembersHolder implements CustomMembersHolder {
    public static final Key<String> DOCUMENTATION = Key.create("GdslDocumentation");
    public static final Key<String> DOCUMENTATION_URL = Key.create("GdslDocumentationUrl");
    private final List<PsiElement> myDeclarations = new ArrayList<>();

    public static NonCodeMembersHolder generateMembers(List<Map> methods, PsiFile place) {
        Map<List<Map>, NonCodeMembersHolder> map = CachedValuesManager.getManager(place.getProject()).getCachedValue(
            place,
            () -> {
                Map<List<Map>, NonCodeMembersHolder> map1 = Maps.newConcurrentSoftHashMap();
                return CachedValueProvider.Result.create(map1, PsiModificationTracker.MODIFICATION_COUNT);
            }
        );

        NonCodeMembersHolder result = map.get(methods);
        if (result == null) {
            map.put(methods, result = new NonCodeMembersHolder(methods, place));
        }
        return result;
    }

    private NonCodeMembersHolder(List<Map> data, PsiElement place) {
        PsiManager manager = place.getManager();
        for (Map prop : data) {
            Object declType = prop.get("declarationType");
            if (declType == DeclarationType.CLOSURE) {
                PsiElement closureDescriptor = createClosureDescriptor(prop, place, manager);
                if (closureDescriptor != null) {
                    myDeclarations.add(closureDescriptor);
                }
            }
            else if (declType == DeclarationType.VARIABLE) {
                myDeclarations.add(createVariable(prop, place, manager));
            }
            else {
                //declarationType == DeclarationType.METHOD
                PsiElement method = createMethod(prop, place, manager);
                myDeclarations.add(method);
            }
        }
    }

    private static PsiElement createVariable(Map prop, PsiElement place, PsiManager manager) {
        String name = String.valueOf(prop.get("name"));
        String type = String.valueOf(prop.get("type"));
        return new GrLightVariable(manager, name, type, Collections.<PsiElement>emptyList(), place.getContainingFile());
    }

    @Nullable
    private static PsiElement createClosureDescriptor(Map prop, PsiElement place, PsiManager manager) {
        ClosureDescriptor closure = new ClosureDescriptor(manager);

        if (!(prop.get("method") instanceof Map method)) {
            return null;
        }

        closure.setMethod(method);

//        closure.setReturnType(convertToPsiType(String.valueOf(prop.get("type")), place));
        if (prop.get("params") instanceof Map closureParams) {
            boolean first = true;
            for (Object paramName : closureParams.keySet()) {
                Object value = closureParams.get(paramName);
                boolean isNamed = first && value instanceof List;
                first = false;
                String typeName = isNamed ? CommonClassNames.JAVA_UTIL_MAP : String.valueOf(value);
                closure.addParameter(typeName, String.valueOf(paramName));
            }
        }

        Object doc = prop.get("doc");
        if (doc instanceof String) {
            closure.putUserData(DOCUMENTATION, (String) doc);
        }

        Object docUrl = prop.get("docUrl");
        if (docUrl instanceof String) {
            closure.putUserData(DOCUMENTATION_URL, (String) docUrl);
        }

        return closure;
    }

    private static GrLightMethodBuilder createMethod(Map prop, PsiElement place, PsiManager manager) {
        String name = String.valueOf(prop.get("name"));

        GrLightMethodBuilder method = new GrLightMethodBuilder(manager, name).addModifier(PsiModifier.PUBLIC);

        if (Boolean.TRUE.equals(prop.get("constructor"))) {
            method.setConstructor(true);
        }
        else {
            method.setReturnType(convertToPsiType(String.valueOf(prop.get("type")), place));
        }

        if (prop.get("params") instanceof Map params) {
            boolean first = true;
            for (Object paramName : params.keySet()) {
                Object value = params.get(paramName);
                boolean isNamed = first && value instanceof List;
                first = false;
                String typeName = isNamed ? CommonClassNames.JAVA_UTIL_MAP : String.valueOf(value);
                method.addParameter(String.valueOf(paramName), convertToPsiType(typeName, place), false);

                if (isNamed) {
                    Map<String, NamedArgumentDescriptor> namedParams = new HashMap<>();
                    for (Object o : (List) value) {
                        if (o instanceof CustomMembersGenerator.ParameterDescriptor descriptor) {
                            namedParams.put(descriptor.name, descriptor.descriptor);
                        }
                    }
                    method.setNamedParameters(namedParams);
                }
            }
        }

        if (Boolean.TRUE.equals(prop.get("isStatic"))) {
            method.addModifier(PsiModifier.STATIC);
        }

        Object bindsTo = prop.get("bindsTo");
        if (bindsTo instanceof PsiElement) {
            method.setNavigationElement((PsiElement) bindsTo);
        }

        Object toThrow = prop.get(CustomMembersGenerator.THROWS);
        if (toThrow instanceof List) {
            for (Object o : ((List) toThrow)) {
                PsiType psiType = convertToPsiType(String.valueOf(o), place);
                if (psiType instanceof PsiClassType) {
                    method.addException((PsiClassType) psiType);
                }
            }
        }

        Object doc = prop.get("doc");
        if (doc instanceof String) {
            method.putUserData(DOCUMENTATION, (String) doc);
        }

        Object docUrl = prop.get("docUrl");
        if (docUrl instanceof String) {
            method.putUserData(DOCUMENTATION_URL, (String) docUrl);
        }

        if (prop.get("containingClass") instanceof String qName) {
            PsiClass foundClass = JavaPsiFacade.getInstance(manager.getProject()).findClass(qName, place.getResolveScope());
            if (foundClass != null) {
                method.setContainingClass(foundClass);
            }
        }
        return method;
    }

    private static PsiType convertToPsiType(String type, PsiElement place) {
        return JavaPsiFacade.getElementFactory(place.getProject()).createTypeFromText(type, place);
    }

    @Override
    public boolean processMembers(GroovyClassDescriptor descriptor, PsiScopeProcessor processor, ResolveState state) {
        for (PsiElement method : myDeclarations) {
            if (!processor.execute(method, state)) {
                return false;
            }
        }
        return true;
    }
}
