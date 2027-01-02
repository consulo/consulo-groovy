package org.jetbrains.plugins.groovy.impl.intentions.declaration;

import com.intellij.java.language.psi.PsiType;
import consulo.annotation.access.RequiredReadAction;
import consulo.codeEditor.Editor;
import consulo.groovy.impl.localize.GroovyIntentionLocalize;
import consulo.language.Language;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.intention.IntentionExample;
import consulo.language.editor.intention.preview.IntentionPreviewInfo;
import consulo.language.psi.PsiElement;
import consulo.language.psi.util.PsiTreeUtil;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.project.Project;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.GroovyFileType;
import org.jetbrains.plugins.groovy.GroovyLanguage;
import org.jetbrains.plugins.groovy.impl.intentions.base.Intention;
import org.jetbrains.plugins.groovy.impl.intentions.base.PsiElementPredicate;
import org.jetbrains.plugins.groovy.impl.refactoring.introduce.variable.GrIntroduceVariableHandler;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrAssignmentExpression;
import org.jetbrains.plugins.groovy.lang.psi.api.statements.expressions.GrExpression;
import org.jetbrains.plugins.groovy.lang.psi.util.PsiUtil;

import java.util.List;

/**
 * Groovy Introduce local variable intention.
 *
 * @author siosio
 */
public class GrIntroduceLocalVariableIntention extends Intention {
    @Override
    public String getId() {
        return "groovy.GrIntroduceLocalVariableIntention";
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
        return GroovyIntentionLocalize.intentionGrIntroduceLocalVariableDescription();
    }

    @Override
    public List<IntentionExample> getExamples() {
        return List.of(new IntentionExample(
            GroovyFileType.INSTANCE,
            GroovyIntentionLocalize.intentionGrIntroduceLocalVariableBefore(),
            GroovyIntentionLocalize.intentionGrIntroduceLocalVariableAfter()
        ));
    }

    @Nonnull
    @Override
    public LocalizeValue getName() {
        return GroovyIntentionLocalize.grIntroduceLocalVariableIntentionName();
    }

    @RequiredReadAction
    protected PsiElement getTargetExpression(@Nonnull PsiElement element) {
        if (isTargetVisible(element)) {
            return element;
        }
        PsiElement expression = PsiTreeUtil.getParentOfType(element, GrExpression.class);
        return expression == null ? null : getTargetExpression(expression);
    }

    @RequiredReadAction
    private static boolean isTargetVisible(PsiElement element) {
        return PsiUtil.isExpressionStatement(element)
            && element instanceof GrExpression expression
            && expression.getType() != PsiType.VOID
            && PsiTreeUtil.getParentOfType(element, GrAssignmentExpression.class) == null;
    }

    @RequiredReadAction
    protected void setSelection(Editor editor, PsiElement element) {
        int offset = element.getTextOffset();
        int length = element.getTextLength();
        editor.getSelectionModel().setSelection(offset, offset + length);
    }

    @Override
    @RequiredReadAction
    protected void processIntention(@Nonnull PsiElement element, Project project, Editor editor) throws IncorrectOperationException {
        setSelection(editor, getTargetExpression(element));
        new GrIntroduceVariableHandler().invoke(project, editor, element.getContainingFile(), null);
    }

    @Nonnull
    @Override
    @RequiredReadAction
    protected PsiElementPredicate getElementPredicate() {
        return element -> element != null && getTargetExpression(element) != null;
    }

    @Nonnull
    @Override
    @RequiredReadAction
    protected IntentionPreviewInfo generatePreview(IntentionContext previewContext) {
        return IntentionPreviewInfo.EMPTY;
    }
}

