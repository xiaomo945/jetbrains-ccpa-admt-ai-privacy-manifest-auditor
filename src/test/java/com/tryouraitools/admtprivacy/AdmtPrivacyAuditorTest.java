package com.tryouraitools.admtprivacy;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AdmtPrivacyAuditorTest {

    @Test
    void detectsAdmtGpcAndPrivacyManifestIssues() {
        String code = "export function run(c) { return resume_screen(c) + gtag('config', 'G-1'); }";
        AdmtPrivacyAuditor.AuditResult r = AdmtPrivacyAuditor.scanContent("src/hiring.js", code);
        assertTrue(r.findings.stream().anyMatch(f -> "CCPA_ADMT_PREUSE_NOTICE_MISSING".equals(f.rule)));
        assertTrue(r.findings.stream().anyMatch(f -> "US_GPC_CLIENT_SIGNAL_MISSING".equals(f.rule)));

        AdmtPrivacyAuditor.AuditResult gpcBad = AdmtPrivacyAuditor.scanContent(".well-known/gpc.json", "{\"gpc\":false}");
        assertTrue(gpcBad.findings.stream().anyMatch(f -> "US_GPC_MANIFEST_FALSE".equals(f.rule)));

        String md = AdmtPrivacyAuditor.buildMarkdownReport(r);
        assertTrue(md.contains("prod_2yrRHr0OZdowtBmDmryynL"));
        assertFalse(md.contains("useaitools.me"));
        assertFalse(md.contains("\u2014"));
        assertTrue(AdmtPrivacyAuditor.buildStarterXcprivacy().contains("CA92.1"));
    }
}
