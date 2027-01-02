/*
 * Copyright 2000-2011 JetBrains s.r.o.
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
package org.jetbrains.plugins.groovy.impl.refactoring.convertToJava;

import com.intellij.java.impl.codeInsight.daemon.impl.quickfix.MoveClassToSeparateFileFix;
import com.intellij.java.language.psi.JavaDirectoryService;
import com.intellij.java.language.psi.PsiClass;
import com.intellij.java.language.psi.PsiJavaFile;
import com.intellij.java.language.psi.codeStyle.JavaCodeStyleManager;
import consulo.annotation.access.RequiredReadAction;
import consulo.annotation.access.RequiredWriteAction;
import consulo.document.Document;
import consulo.fileEditor.FileEditorManager;
import consulo.groovy.impl.localize.GroovyRefactoringLocalize;
import consulo.language.codeStyle.CodeStyleManager;
import consulo.language.editor.intention.IntentionContext;
import consulo.language.editor.refactoring.BaseRefactoringProcessor;
import consulo.language.editor.refactoring.localize.RefactoringLocalize;
import consulo.language.editor.refactoring.ui.UsageViewDescriptorAdapter;
import consulo.language.psi.PsiDirectory;
import consulo.language.psi.PsiDocumentManager;
import consulo.language.psi.PsiElement;
import consulo.language.psi.PsiFile;
import consulo.language.util.IncorrectOperationException;
import consulo.localize.LocalizeValue;
import consulo.logging.Logger;
import consulo.navigation.OpenFileDescriptor;
import consulo.navigation.OpenFileDescriptorFactory;
import consulo.project.Project;
import consulo.ui.MessageBoxes;
import consulo.usage.UsageInfo;
import consulo.usage.UsageViewDescriptor;
import consulo.util.io.FileUtil;
import jakarta.annotation.Nonnull;
import org.jetbrains.plugins.groovy.lang.psi.GroovyFile;

import java.util.HashSet;
import java.util.Set;

/**
 * @author Maxim.Medvedev
 */
public class ConvertToJavaProcessor extends BaseRefactoringProcessor {
    private static Logger LOG = Logger.getInstance(ConvertToJavaProcessor.class);

    private GroovyFile[] myFiles;

    protected ConvertToJavaProcessor(Project project, GroovyFile... files) {
        super(project);
        myFiles = files;
    }

    @Nonnull
    @Override
    protected UsageViewDescriptor createUsageViewDescriptor(@Nonnull UsageInfo[] usages) {
        return new UsageViewDescriptorAdapter() {
            @Nonnull
            @Override
            public PsiElement[] getElements() {
                return myFiles;
            }

            @Override
            public String getProcessedElementsHeader() {
                return GroovyRefactoringLocalize.filesToBeConverted().get();
            }
        };
    }

    @Nonnull
    @Override
    protected UsageInfo[] findUsages() {
        return UsageInfo.EMPTY_ARRAY;
    }

    //private static String
    @Override
    @RequiredWriteAction
    protected void performRefactoring(@Nonnull UsageInfo[] usages) {
        GeneratorClassNameProvider classNameProvider = new GeneratorClassNameProvider();

        ExpressionContext context = new ExpressionContext(myProject, myFiles);
        ClassGenerator classGenerator = new ClassGenerator(classNameProvider, new ClassItemGeneratorImpl(context));

        for (GroovyFile file : myFiles) {
            PsiClass[] classes = file.getClasses();
            StringBuilder builder = new StringBuilder();
            boolean first = true;
            for (PsiClass aClass : classes) {
                classGenerator.writeTypeDefinition(builder, aClass, true, first);
                first = false;
                builder.append('\n');
            }

            Document document = PsiDocumentManager.getInstance(myProject).getDocument(file);
            LOG.assertTrue(document != null);
            document.setText(builder.toString());
            PsiDocumentManager.getInstance(myProject).commitDocument(document);
            String fileName = getNewFileName(file);
            PsiElement newFile;
            try {
                newFile = file.setName(fileName);
            }
            catch (IncorrectOperationException e) {
                runAfterRefactoring(
                    () -> MessageBoxes.okError(LocalizeValue.ofNullable(e.getMessage()))
                        .title(RefactoringLocalize.errorTitle())
                        .showAsync(myProject)
                );
                return;
            }

            doPostProcessing(newFile);
        }
    }

    @RequiredWriteAction
    private void doPostProcessing(PsiElement newFile) {
        if (myProject.getApplication().isUnitTestMode()) {
            return;
        }
        // don't move classes to new files with corresponding class names and reformat

        if (!(newFile instanceof PsiJavaFile)) {
            LOG.info(".java is not assigned to java file type");
            return;
        }

        newFile = JavaCodeStyleManager.getInstance(myProject).shortenClassReferences(newFile);
        newFile = CodeStyleManager.getInstance(myProject).reformat(newFile);
        PsiClass[] inner = ((PsiJavaFile) newFile).getClasses();
        for (PsiClass psiClass : inner) {
            MoveClassToSeparateFileFix fix = new MoveClassToSeparateFileFix(psiClass);
            if (fix.isAvailable(IntentionContext.of(myProject, null, (PsiFile) newFile).createDescriptor(fix))) {
                moveToSeparateFile(psiClass, (PsiFile) newFile);
            }
        }
    }

    /**
     * Moves {@code psiClass} to a file of its own next to {@code file}, and opens that file once the refactoring is done.
     */
    @RequiredWriteAction
    private void moveToSeparateFile(PsiClass psiClass, PsiFile file) {
        PsiDirectory dir = file.getContainingDirectory();
        try {
            String name = psiClass.getName();
            JavaDirectoryService directoryService = JavaDirectoryService.getInstance();
            PsiClass placeHolder = psiClass.isInterface()
                ? directoryService.createInterface(dir, name)
                : directoryService.createClass(dir, name);
            PsiClass newClass = (PsiClass) placeHolder.replace(psiClass);
            psiClass.delete();

            OpenFileDescriptor descriptor = OpenFileDescriptorFactory.getInstance(myProject)
                .builder(newClass.getContainingFile().getVirtualFile())
                .offset(newClass.getTextOffset())
                .build();
            runAfterRefactoring(() -> FileEditorManager.getInstance(myProject).openTextEditorAsync(descriptor, true));
        }
        catch (IncorrectOperationException e) {
            LOG.error(e);
        }
    }

    @RequiredReadAction
    private static String getNewFileName(GroovyFile file) {
        PsiDirectory dir = file.getContainingDirectory();
        LOG.assertTrue(dir != null);


        PsiFile[] files = dir.getFiles();
        Set<String> fileNames = new HashSet<>();
        for (PsiFile psiFile : files) {
            fileNames.add(psiFile.getName());
        }
        String prefix = FileUtil.getNameWithoutExtension(file.getName());
        String fileName = prefix + ".java";
        int index = 1;
        while (fileNames.contains(fileName)) {
            fileName = prefix + index + ".java";
        }
        return fileName;
    }

    @Nonnull
    @Override
    protected LocalizeValue getCommandName() {
        return GroovyRefactoringLocalize.convertingFilesToJava();
    }
}
