package com.tryouraitools.admtprivacy;

import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class GenerateXcprivacyAction extends AnAction implements DumbAware {

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null || project.getBasePath() == null) return;
        try {
            Path target = Path.of(project.getBasePath()).resolve("PrivacyInfo.xcprivacy");
            String content = AdmtPrivacyAuditor.buildStarterXcprivacy();
            Files.writeString(target, content, StandardCharsets.UTF_8);
            AdmtToolWindowFactory.updateResults(project, "Generated PrivacyInfo.xcprivacy starter", content);
        } catch (Exception ex) {
            Messages.showErrorDialog(project, "Write error: " + ex.getMessage(), "Error");
        }
    }
}
