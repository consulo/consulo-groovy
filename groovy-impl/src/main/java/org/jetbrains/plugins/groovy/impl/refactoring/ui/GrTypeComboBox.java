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
package org.jetbrains.plugins.groovy.impl.refactoring.ui;

import com.intellij.java.language.psi.*;
import consulo.application.ui.UISettings;
import consulo.language.psi.PsiElement;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.ui.ComboBox;
import consulo.ui.Component;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.event.details.KeyCode;
import consulo.ui.event.details.KeyStroke;
import consulo.ui.event.details.ModifiedInputDetails.Modifier;
import consulo.ui.ex.action.AnAction;
import consulo.ui.ex.action.AnActionEvent;
import consulo.ui.ex.action.CustomShortcutSet;
import consulo.ui.ex.action.KeyboardShortcut;
import consulo.ui.model.FlatDataModel;
import consulo.ui.model.MutableFlatDataModel;
import org.jetbrains.plugins.groovy.impl.refactoring.GroovyRefactoringUtil;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrNewExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrReferenceExpression;
import org.jetbrains.plugins.groovy.lang.psi.impl.PsiImplUtil;
import org.jetbrains.plugins.groovy.lang.psi.impl.statements.expressions.TypesUtil;
import org.jetbrains.plugins.groovy.lang.psi.util.GroovyCommonClassNames;
import org.jspecify.annotations.Nullable;

import java.util.*;

/**
 * The type combo box of the Groovy introduce and extract dialogs: {@code def} and the types the expression may be declared with.
 *
 * @author Maxim.Medvedev
 */
public class GrTypeComboBox {
    private static final Logger LOG = Logger.getInstance(GrTypeComboBox.class);

    private final MutableFlatDataModel<PsiTypeItem> myItems = FlatDataModel.of(List.of());
    private final ComboBox<PsiTypeItem> myComboBox;

    @RequiredUIAccess
    public static GrTypeComboBox createTypeComboBoxWithDefType(@Nullable PsiType type, PsiElement context) {
        return new GrTypeComboBox(type, null, true, context, false);
    }

    @RequiredUIAccess
    public static GrTypeComboBox createTypeComboBoxFromExpression(GrExpression expression) {
        return createTypeComboBoxFromExpression(expression, false);
    }

    @RequiredUIAccess
    public static GrTypeComboBox createTypeComboBoxFromExpression(GrExpression expression, boolean selectDef) {
        PsiType type = expression.getType();
        if (expression instanceof GrReferenceExpression referenceExpression && referenceExpression.resolve() instanceof PsiClass) {
            type = TypesUtil.createJavaLangClassType(type, expression.getProject(), expression.getResolveScope());
        }
        if (GroovyRefactoringUtil.isDiamondNewOperator(expression)) {
            LOG.assertTrue(expression instanceof GrNewExpression);
            PsiType expected = PsiImplUtil.inferExpectedTypeForDiamond(expression);
            return new GrTypeComboBox(type, expected, expected == null, expression, selectDef);
        }
        if (type == PsiType.NULL) {
            type = PsiType.getJavaLangObject(expression.getManager(), expression.getResolveScope());
        }
        return new GrTypeComboBox(type, null, true, expression, selectDef);
    }

    @RequiredUIAccess
    public static GrTypeComboBox createEmptyTypeComboBox() {
        return new GrTypeComboBox(null, null, false, null, false);
    }

    @RequiredUIAccess
    private GrTypeComboBox(
        @Nullable PsiType type,
        @Nullable PsiType min,
        boolean createDef,
        @Nullable PsiElement context,
        boolean selectDef
    ) {
        LOG.assertTrue(min == null || context != null);
        LOG.assertTrue(type == null || context != null);

        PsiType upperType = type instanceof PsiDisjunctionType disjunctionType ? disjunctionType.getLeastUpperBound() : type;

        Map<String, PsiType> types = Collections.emptyMap();
        if (upperType != null && context != null) {
            types = getCompatibleTypeNames(upperType, min, context);
        }

        if (createDef || types.isEmpty()) {
            myItems.add(new PsiTypeItem(null));
        }

        if (upperType != null && upperType.equalsToText(GroovyCommonClassNames.JAVA_MATH_BIG_DECIMAL)) {
            myItems.add(new PsiTypeItem(PsiType.DOUBLE));
        }

        for (PsiType compatibleType : types.values()) {
            myItems.add(new PsiTypeItem(compatibleType));
        }

        myComboBox = ComboBox.create(myItems);
        myComboBox.setTextRenderer(item -> item == null ? LocalizeValue.empty() : LocalizeValue.of(item.toString()));
        if (myItems.getSize() > 0) {
            myComboBox.setValue(myItems.get(!selectDef && createDef && myItems.getSize() > 1 ? 1 : 0));
        }
    }

    public ComboBox<?> getComponent() {
        return myComboBox;
    }

    @RequiredUIAccess
    public void addValueListener(Runnable listener) {
        myComboBox.addValueListener(event -> listener.run());
    }

    @RequiredUIAccess
    public void addClosureTypesFrom(@Nullable PsiType type, PsiElement context) {
        PsiElementFactory factory = JavaPsiFacade.getElementFactory(context.getProject());
        PsiType cl;
        if (type == null) {
            cl = factory.createTypeFromText(GroovyCommonClassNames.GROOVY_LANG_CLOSURE, context);
        }
        else {
            cl = factory.createTypeFromText(GroovyCommonClassNames.GROOVY_LANG_CLOSURE + '<' + type.getCanonicalText() + '>', context);
        }
        myItems.add(new PsiTypeItem(cl, true));
        if (myComboBox.getValue() == null) {
            myComboBox.setValue(myItems.get(0));
        }
    }

    @RequiredUIAccess
    public void selectLast() {
        int size = myItems.getSize();
        if (size > 0) {
            myComboBox.setValue(myItems.get(size - 1));
        }
    }

    public @Nullable PsiType getSelectedType() {
        PsiTypeItem selected = myComboBox.getValue();
        return selected == null ? null : selected.getType();
    }

    public boolean isClosureSelected() {
        PsiTypeItem selected = myComboBox.getValue();
        return selected != null && selected.isClosure();
    }

    private static Map<String, PsiType> getCompatibleTypeNames(PsiType type, @Nullable PsiType min, PsiElement context) {
        PsiType current = type instanceof PsiDisjunctionType disjunctionType ? disjunctionType.getLeastUpperBound() : type;

        // if initial type is not assignable to min type we don't take into consideration min type.
        PsiType minType = min != null && !TypesUtil.isAssignable(min, current, context) ? null : min;

        Map<String, PsiType> map = new LinkedHashMap<>();
        PsiPrimitiveType unboxed = PsiPrimitiveType.getUnboxedType(current);
        if (unboxed != null) {
            current = unboxed;
        }
        Set<PsiType> set = new LinkedHashSet<>();
        set.add(current);
        while (!set.isEmpty()) {
            PsiType cur = set.iterator().next();
            set.remove(cur);
            if (!map.containsValue(cur) && (minType == null || TypesUtil.isAssignable(minType, cur, context))) {
                if (isPartiallySubstituted(cur)) {
                    LOG.assertTrue(cur instanceof PsiClassType);
                    PsiClassType rawType = ((PsiClassType) cur).rawType();
                    map.put(rawType.getPresentableText(), rawType);
                }
                else {
                    map.put(cur.getPresentableText(), cur);
                }
                for (PsiType superType : cur.getSuperTypes()) {
                    if (!map.containsValue(superType)) {
                        set.add(superType);
                    }
                }
            }
        }
        return map;
    }

    private static boolean isPartiallySubstituted(PsiType type) {
        if (!(type instanceof PsiClassType classType)) {
            return false;
        }
        PsiType[] parameters = classType.getParameters();

        PsiClassType.ClassResolveResult classResolveResult = classType.resolveGenerics();
        PsiClass clazz = classResolveResult.getElement();
        if (clazz == null) {
            return false;
        }

        return clazz.getTypeParameters().length != parameters.length;
    }

    /**
     * Alt+Up and Alt+Down in the component walk the types of the combo box.
     */
    @RequiredUIAccess
    public static void registerUpDownHint(Component component, GrTypeComboBox combo) {
        registerScrollAction(component, combo, KeyCode.UP, -1);
        registerScrollAction(component, combo, KeyCode.DOWN, 1);
    }

    @RequiredUIAccess
    private static void registerScrollAction(Component component, GrTypeComboBox combo, KeyCode keyCode, int delta) {
        AnAction arrow = new AnAction() {
            @Override
            @RequiredUIAccess
            public void actionPerformed(AnActionEvent e) {
                combo.scrollBy(delta);
            }
        };
        KeyboardShortcut shortcut = new KeyboardShortcut(KeyStroke.pressed(keyCode, Modifier.ALT), null);
        arrow.registerCustomShortcutSet(new CustomShortcutSet(shortcut), component);
    }

    @RequiredUIAccess
    private void scrollBy(int delta) {
        int size = myItems.getSize();
        if (size == 0) {
            return;
        }
        PsiTypeItem selected = myComboBox.getValue();
        int next = (selected == null ? 0 : myItems.indexOf(selected)) + delta;
        if (next < 0 || next >= size) {
            if (!UISettings.getInstance().CYCLE_SCROLLING) {
                return;
            }
            next = (next + size) % size;
        }
        myComboBox.setValue(myItems.get(next));
    }

    private static class PsiTypeItem {
        private final @Nullable PsiType myType;

        private final boolean myClosure;

        private PsiTypeItem(@Nullable PsiType type) {
            this(type, false);
        }

        private PsiTypeItem(@Nullable PsiType type, boolean closure) {
            myType = type;
            myClosure = closure;
        }

        public @Nullable PsiType getType() {
            return myType;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (o == null || getClass() != o.getClass()) {
                return false;
            }
            PsiTypeItem that = (PsiTypeItem) o;
            return Objects.equals(myType, that.myType);
        }

        @Override
        public int hashCode() {
            return myType == null ? 0 : myType.hashCode();
        }

        @Override
        public String toString() {
            return myType == null ? "def" : myType.getPresentableText();
        }

        public boolean isClosure() {
            return myClosure;
        }
    }
}
