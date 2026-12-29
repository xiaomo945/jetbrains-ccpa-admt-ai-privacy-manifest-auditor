package com.tryouraitools.admtprivacy;

import com.intellij.ide.BrowserUtil;
import com.intellij.openapi.actionSystem.ActionUpdateThread;
import com.intellij.openapi.actionSystem.AnAction;
import com.intellij.openapi.actionSystem.AnActionEvent;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.openapi.progress.ProgressManager;
import com.intellij.openapi.progress.Task;
import com.intellij.openapi.project.DumbAware;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public final class CheckLiveGpcAction extends AnAction implements DumbAware {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Override
    public @NotNull ActionUpdateThread getActionUpdateThread() {
        return ActionUpdateThread.BGT;
    }

    @Override
    public void actionPerformed(@NotNull AnActionEvent e) {
        Project project = e.getProject();
        if (project == null) return;
        String input = Messages.showInputDialog(
                project,
                "Enter a public HTTPS URL to audit live Sec-GPC: 1 headers & /.well-known/gpc.json (2 free calls/day per IP):",
                "Live Sec-GPC Verification",
                Messages.getQuestionIcon(),
                "https://example.com",
                null
        );
        if (input == null || input.isBlank()) return;
        String targetUrl = input.trim();
        if (!targetUrl.startsWith("https://")) {
            Messages.showErrorDialog(project, "Enter a valid public https:// URL.", "Invalid URL");
            return;
        }

        ProgressManager.getInstance().run(new Task.Backgroundable(project, "Checking live Sec-GPC headers & gpc.json", false) {
            @Override
            public void run(@NotNull ProgressIndicator indicator) {
                try {
                    String payload = "{\"url\":\"" + AdmtPrivacyAuditor.jsonEscape(targetUrl) + "\"}";
                    HttpRequest.Builder req = HttpRequest.newBuilder()
                            .uri(URI.create(AdmtPrivacyAuditor.API_BASE_URL + "/v1/validate/sec-gpc"))
                            .timeout(Duration.ofSeconds(15))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(payload));
                    String key = AdmtKeyStore.loadKey();
                    if (key != null && !key.isBlank()) req.header("Authorization", "Bearer " + key.trim());
                    HttpResponse<String> resp = HTTP.send(req.build(), HttpResponse.BodyHandlers.ofString());
                    int code = resp.statusCode();
                    String body = resp.body() == null ? "" : resp.body();

                    ApplicationManager.getApplication().invokeLater(() -> {
                        if (code == 402 || code == 429) {
                            AdmtToolWindowFactory.updateResults(project,
                                    "Free daily limit reached (2/day per IP). Upgrade to $9 30-Day Starter Pass.",
                                    body + "\n\nGet $9 Pass: " + AdmtPrivacyAuditor.STARTER_PASS_9_URL);
                            int choice = Messages.showDialog(project,
                                    "Free daily live Sec-GPC limit reached (2/day per IP). Unlock 1,000 checks for 30 days ($9, no auto-renew)?",
                                    "Quota Reached", new String[]{"Get $9 Starter Pass", "Close"}, 0, Messages.getWarningIcon());
                            if (choice == 0) BrowserUtil.browse(AdmtPrivacyAuditor.STARTER_PASS_9_URL);
                        } else {
                            AdmtToolWindowFactory.updateResults(project, "Live Sec-GPC HTTP " + code + " for " + targetUrl, body);
                        }
                    });
                } catch (Exception ex) {
                    ApplicationManager.getApplication().invokeLater(() ->
                            AdmtToolWindowFactory.updateResults(project, "Live check error: " + ex.getMessage(), ex.toString()));
                }
            }
        });
    }
}
