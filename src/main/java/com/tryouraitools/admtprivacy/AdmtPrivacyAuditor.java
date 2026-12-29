package com.tryouraitools.admtprivacy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AdmtPrivacyAuditor {

    public static final String API_BASE_URL = "https://einvoice-api.tryouraitools.com";
    public static final String WEB_GRADER_URL = "https://tryouraitools.com/tools/ca-admt-gpc-notice-grader/?utm_source=jetbrains&utm_medium=marketplace&utm_campaign=exp018_admt_privacy_jb";
    public static final String STARTER_PASS_9_URL = "https://www.creem.io/product/prod_2yrRHr0OZdowtBmDmryynL";
    public static final String ADMT_KIT_URL = "https://www.creem.io/product/prod_2aFwfluO92dDHwNnLTdLkC";
    public static final String TEAM_PASS_49_URL = "https://www.creem.io/product/prod_1CENIyBiLdpYRZkObnGTce";
    public static final String CLAIM_URL = "https://einvoice-api.tryouraitools.com/claim";
    public static final String STARTER_PACK_9_URL = "https://www.creem.io/product/prod_4PLpRylHKkJvatLkeJQiUX";

    public static final String MANAGER_EXPENSE_NOTE =
            "Subject: Compliance Approval - CCPA ADMT 2027, Sec-GPC & iOS PrivacyInfo.xcprivacy Toolkit ($9-$49)\n\n" +
            "Hi Manager,\n" +
            "California CCPA ADMT rules enforce on 2027-01-01 ($2,849-$8,547/violation) alongside Apple PrivacyInfo.xcprivacy App Store checks:\n" +
            "- 30-Day Starter Pass ($9 one-time, 1,000 live Sec-GPC checks/30d, no auto-renew): " + STARTER_PASS_9_URL + "\n" +
            "- CCPA ADMT Legal Ops Kit: " + ADMT_KIT_URL + "\n" +
            "- 90-Day Team Pass ($49 one-time, up to 5 devs, 15,000 calls, zero auto-renew): " + TEAM_PASS_49_URL + "\n" +
            "- Key Claim & mcp.json: " + CLAIM_URL + "\n" +
            "- 2027 Compliance Starter Pack ($9 one-time): " + STARTER_PACK_9_URL + "\n\n" +
            "Creem issues an instant PDF tax/VAT receipt at checkout for accounting.\n" +
            "Best regards,";

    private static final Set<String> SKIP_DIRS = Set.of(
            ".git", "node_modules", ".next", ".nuxt", "dist", "build", "out", "coverage",
            ".venv", "venv", "Pods", "DerivedData", ".gradle", ".idea", ".admt-privacy-audit"
    );

    private static final Set<String> CODE_EXTS = Set.of(".js", ".jsx", ".ts", ".tsx", ".mjs", ".cjs", ".vue", ".svelte", ".astro", ".html", ".py");
    private static final Set<String> IOS_EXTS = Set.of(".swift", ".m", ".mm");

    private static final Pattern ADMT_TRIGGER = Pattern.compile("(?:resume[_-]?screen|candidate[_-]?scor|credit[_-]?scor|loan[_-]?eligib|tenant[_-]?screen|employee[_-]?monitor|automated[_-]?decision|behavioral[_-]?profil|risk[_-]?scor(?:e|ing)|\\bhiring(?:decision|score|model)?\\b|\\badmt\\b)", Pattern.CASE_INSENSITIVE);
    private static final Pattern ADMT_NOTICE = Pattern.compile("\\b(?:admt|pre[-_ ]?use[_ ]?notice|opt[-_ ]?out|human[-_ ]?review|appeal[-_ ]?decision|california[-_ ]?privacy|ccpa)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern TRACKER_RE = Pattern.compile("\\b(?:gtag|fbq|analytics\\.track|mixpanel\\.track|tiktokAnalytics|pixel\\s*\\()\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern GPC_SIGNAL = Pattern.compile("\\b(?:globalPrivacyControl|sec-gpc)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern XC_CATEGORY = Pattern.compile("NSPrivacyAccessedAPICategory([A-Za-z0-9_]+)");
    private static final Pattern XC_REASON = Pattern.compile("<string>\\s*[A-Z0-9]{4}\\.\\d+\\s*</string>");
    private static final Pattern XC_TRACKING = Pattern.compile("<key>\\s*NSPrivacyTracking\\s*</key>", Pattern.CASE_INSENSITIVE);

    private record AppleApi(String id, String category, String reason, Pattern pattern) {}

    private static final List<AppleApi> APPLE_APIS = List.of(
            new AppleApi("USER_DEFAULTS", "NSPrivacyAccessedAPICategoryUserDefaults", "CA92.1", Pattern.compile("\\b(?:UserDefaults\\.standard|NSUserDefaults)\\b")),
            new AppleApi("FILE_TIMESTAMP", "NSPrivacyAccessedAPICategoryFileTimestamp", "C617.1", Pattern.compile("\\b(?:URLResourceKey\\.contentModificationDateKey|NSFileModificationDate|creationDate)\\b")),
            new AppleApi("SYSTEM_BOOT_TIME", "NSPrivacyAccessedAPICategorySystemBootTime", "35F9.1", Pattern.compile("\\b(?:ProcessInfo\\.processInfo\\.systemUptime|mach_absolute_time)\\b")),
            new AppleApi("DISK_SPACE", "NSPrivacyAccessedAPICategoryDiskSpace", "E174.1", Pattern.compile("\\b(?:volumeAvailableCapacityKey|volumeTotalCapacityKey|NSFileSystemFreeSize)\\b"))
    );

    private AdmtPrivacyAuditor() {}

    public static final class Finding {
        public final String rule;
        public final String severity;
        public final String file;
        public final int line;
        public final String detail;

        public Finding(String rule, String severity, String file, int line, String detail) {
            this.rule = rule;
            this.severity = severity;
            this.file = file;
            this.line = line;
            this.detail = detail;
        }
    }

    public static final class AuditResult {
        public final List<String> scannedFiles;
        public final List<Finding> findings;
        public final int criticalCount;
        public final int highCount;
        public final int warnCount;

        public AuditResult(List<String> scannedFiles, List<Finding> findings) {
            this.scannedFiles = scannedFiles;
            this.findings = findings;
            int c = 0, h = 0, w = 0;
            for (Finding f : findings) {
                if ("CRITICAL".equals(f.severity)) c++;
                else if ("HIGH".equals(f.severity)) h++;
                else w++;
            }
            this.criticalCount = c;
            this.highCount = h;
            this.warnCount = w;
        }
    }

    private static int lineOf(String text, int offset) {
        int line = 1;
        int lim = Math.min(Math.max(0, offset), text.length());
        for (int i = 0; i < lim; i++) {
            if (text.charAt(i) == '\n') line++;
        }
        return line;
    }

    private static String extOf(String rel) {
        int dot = rel.lastIndexOf('.');
        return dot >= 0 ? rel.substring(dot).toLowerCase(Locale.ROOT) : "";
    }

    private static String baseOf(String rel) {
        int idx = rel.lastIndexOf('/');
        return idx >= 0 ? rel.substring(idx + 1) : rel;
    }

    public static AuditResult scanContent(String relPath, String content) {
        String norm = relPath == null ? "app.js" : relPath.replace('\\', '/');
        String text = content == null ? "" : content;
        String base = baseOf(norm);
        String ext = extOf(norm);
        List<Finding> findings = new ArrayList<>();

        if ("gpc.json".equals(base)) {
            if (!text.matches("(?s).*\"gpc\"\\s*:\\s*true.*")) {
                findings.add(new Finding("US_GPC_MANIFEST_FALSE", "CRITICAL", norm, 1,
                        norm + " must declare {\"gpc\": true, \"lastUpdate\": \"YYYY-MM-DD\"} for Global Privacy Control verification."));
            }
            return new AuditResult(List.of(norm), findings);
        }

        if ("PrivacyInfo.xcprivacy".equals(base)) {
            if (!XC_TRACKING.matcher(text).find()) {
                findings.add(new Finding("APPLE_PRIVACY_MISSING_TRACKING_KEY", "HIGH", norm, 1,
                        "PrivacyInfo.xcprivacy is missing NSPrivacyTracking boolean key required by App Store Connect."));
            }
            if (XC_CATEGORY.matcher(text).find() && !XC_REASON.matcher(text).find()) {
                findings.add(new Finding("APPLE_PRIVACY_MISSING_REASON_CODE", "CRITICAL", norm, 1,
                        "PrivacyInfo.xcprivacy declares Required Reason API categories without a valid reason code (e.g. CA92.1, C617.1)."));
            }
            return new AuditResult(List.of(norm), findings);
        }

        if (CODE_EXTS.contains(ext)) {
            Matcher am = ADMT_TRIGGER.matcher(text);
            if (am.find() && !ADMT_NOTICE.matcher(text).find()) {
                findings.add(new Finding("CCPA_ADMT_PREUSE_NOTICE_MISSING", "CRITICAL", norm, lineOf(text, am.start()),
                        "Automated decision-making logic (\"" + am.group(0) + "\") lacks CCPA ADMT 2027 pre-use notice or opt-out handling ($2,849-$8,547/violation risk)."));
            }
            String[] lines = text.split("\n", -1);
            boolean hasGpc = GPC_SIGNAL.matcher(text).find();
            for (int i = 0; i < lines.length; i++) {
                if (TRACKER_RE.matcher(lines[i]).find() && !hasGpc) {
                    findings.add(new Finding("US_GPC_CLIENT_SIGNAL_MISSING", "HIGH", norm, i + 1,
                            "Tracking pixel/call lacks navigator.globalPrivacyControl / Sec-GPC suppression check."));
                }
            }
        }

        return new AuditResult(List.of(norm), findings);
    }

    public static AuditResult scanWorkspace(Path rootDir) throws IOException {
        List<String> scanned = new ArrayList<>();
        List<Finding> findings = new ArrayList<>();
        if (rootDir == null || !Files.exists(rootDir)) {
            return new AuditResult(scanned, findings);
        }

        boolean[] hasGpcJson = {false};
        boolean[] hasTracker = {false};
        boolean[] hasXcprivacy = {false};
        Set<String> declaredAppleCats = new HashSet<>();
        Set<String> usedAppleCats = new LinkedHashSet<>();

        Files.walkFileTree(rootDir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(rootDir) && SKIP_DIRS.contains(dir.getFileName().toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (scanned.size() >= 300) return FileVisitResult.TERMINATE;
                String rel = rootDir.relativize(file).toString().replace('\\', '/');
                String base = baseOf(rel);
                String ext = extOf(rel);
                boolean relevant = CODE_EXTS.contains(ext) || IOS_EXTS.contains(ext)
                        || "gpc.json".equals(base) || "PrivacyInfo.xcprivacy".equals(base);
                if (relevant && attrs.size() <= 512_000L) {
                    try {
                        String text = Files.readString(file, StandardCharsets.UTF_8);
                        scanned.add(rel);
                        if ("gpc.json".equals(base)) hasGpcJson[0] = true;
                        if ("PrivacyInfo.xcprivacy".equals(base)) {
                            hasXcprivacy[0] = true;
                            Matcher cm = XC_CATEGORY.matcher(text);
                            while (cm.find()) declaredAppleCats.add("NSPrivacyAccessedAPICategory" + cm.group(1));
                        }
                        if (CODE_EXTS.contains(ext) && TRACKER_RE.matcher(text).find()) hasTracker[0] = true;
                        if (IOS_EXTS.contains(ext)) {
                            for (AppleApi api : APPLE_APIS) {
                                if (api.pattern.matcher(text).find()) usedAppleCats.add(api.category);
                            }
                        }
                        findings.addAll(scanContent(rel, text).findings);
                    } catch (IOException ignored) {
                        // Skip unreadable files
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });

        if (hasTracker[0] && !hasGpcJson[0]) {
            findings.add(new Finding("US_GPC_WELL_KNOWN_MISSING", "HIGH", ".well-known/gpc.json", 1,
                    "Web/tracking scripts detected without a .well-known/gpc.json support resource."));
        }
        if (!usedAppleCats.isEmpty() && !hasXcprivacy[0]) {
            findings.add(new Finding("APPLE_PRIVACY_MANIFEST_MISSING", "CRITICAL", "PrivacyInfo.xcprivacy", 1,
                    "iOS code calls Apple Required Reason APIs (" + String.join(", ", usedAppleCats) + ") but PrivacyInfo.xcprivacy is missing."));
        } else if (hasXcprivacy[0]) {
            for (String cat : usedAppleCats) {
                if (!declaredAppleCats.contains(cat)) {
                    findings.add(new Finding("APPLE_REQUIRED_REASON_API_UNDECLARED", "CRITICAL", "PrivacyInfo.xcprivacy", 1,
                            "iOS code uses " + cat + " without declaring it in PrivacyInfo.xcprivacy."));
                }
            }
        }

        return new AuditResult(scanned, findings);
    }

    public static String buildStarterGpcJson() {
        return "{\n  \"gpc\": true,\n  \"lastUpdate\": \"2026-12-26\"\n}\n";
    }

    public static String buildStarterXcprivacy() {
        StringBuilder sb = new StringBuilder();
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        sb.append("<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" \"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n");
        sb.append("<plist version=\"1.0\">\n<dict>\n");
        sb.append("  <key>NSPrivacyTracking</key>\n  <false/>\n");
        sb.append("  <key>NSPrivacyTrackingDomains</key>\n  <array/>\n");
        sb.append("  <key>NSPrivacyCollectedDataTypes</key>\n  <array/>\n");
        sb.append("  <key>NSPrivacyAccessedAPITypes</key>\n  <array>\n");
        for (AppleApi api : APPLE_APIS) {
            sb.append("    <dict>\n      <key>NSPrivacyAccessedAPIType</key>\n      <string>")
                    .append(api.category).append("</string>\n      <key>NSPrivacyAccessedAPITypeReasons</key>\n      <array>\n        <string>")
                    .append(api.reason).append("</string>\n      </array>\n    </dict>\n");
        }
        sb.append("  </array>\n</dict>\n</plist>\n");
        return sb.toString();
    }

    public static String buildMarkdownReport(AuditResult res) {
        StringBuilder sb = new StringBuilder();
        sb.append("# CCPA ADMT 2027, Sec-GPC & iOS PrivacyInfo.xcprivacy Audit\n\n");
        sb.append("- **Files Scanned**: ").append(res.scannedFiles.size()).append("\n");
        sb.append("- **Findings**: ")
                .append(res.criticalCount).append(" CRITICAL | ")
                .append(res.highCount).append(" HIGH | ")
                .append(res.warnCount).append(" WARN\n\n");
        if (res.findings.isEmpty()) {
            sb.append("No CCPA ADMT, Sec-GPC, or PrivacyInfo.xcprivacy gaps detected.\n");
        } else {
            sb.append("## Findings\n\n");
            for (Finding f : res.findings) {
                sb.append("- **[").append(f.severity).append("]** `")
                        .append(f.file).append(":").append(f.line).append("` `")
                        .append(f.rule).append("`: ").append(f.detail).append("\n");
            }
        }
        sb.append("\n---\n");
        sb.append("- **Interactive CA ADMT & GPC Notice Grader**: ").append(WEB_GRADER_URL).append("\n");
        sb.append("- **30-Day Starter Pass ($9 via Creem, no auto-renew)**: ").append(STARTER_PASS_9_URL).append("\n");
        sb.append("- **CCPA ADMT Legal Ops Kit**: ").append(ADMT_KIT_URL).append("\n");
        sb.append("- **90-Day Team Pass ($49 one-time, up to 5 devs, 15,000 calls, zero auto-renew)**: ").append(TEAM_PASS_49_URL).append("\n");
        sb.append("- **Key Claim & mcp.json**: ").append(CLAIM_URL).append("\n");
        sb.append("- **2027 Compliance Starter Pack ($9)**: ").append(STARTER_PACK_9_URL).append("\n");
        return sb.toString();
    }

    public static String buildSarifJson(AuditResult res) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"version\": \"2.1.0\",\n");
        sb.append("  \"$schema\": \"https://json.schemastore.org/sarif-2.1.0.json\",\n");
        sb.append("  \"runs\": [{\n    \"tool\": { \"driver\": { \"name\": \"CCPA ADMT 2027, Sec-GPC & iOS Privacy Auditor\", \"informationUri\": \"")
                .append(jsonEscape(WEB_GRADER_URL)).append("\" } },\n");
        sb.append("    \"results\": [\n");
        for (int i = 0; i < res.findings.size(); i++) {
            Finding f = res.findings.get(i);
            String level = "CRITICAL".equals(f.severity) ? "error" : ("HIGH".equals(f.severity) ? "warning" : "note");
            sb.append("      { \"ruleId\": \"").append(jsonEscape(f.rule))
                    .append("\", \"level\": \"").append(level)
                    .append("\", \"message\": { \"text\": \"").append(jsonEscape(f.detail))
                    .append("\" }, \"locations\": [{ \"physicalLocation\": { \"artifactLocation\": { \"uri\": \"")
                    .append(jsonEscape(f.file)).append("\" }, \"region\": { \"startLine\": ")
                    .append(Math.max(1, f.line)).append(" } } }] }")
                    .append(i + 1 < res.findings.size() ? "," : "").append("\n");
        }
        sb.append("    ]\n  }]\n}\n");
        return sb.toString();
    }

    public static String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
    }
}
