package com.niranjankagri.checkout.chaos;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Builds the chaos report from the result files: {@code index.html} (one section per scenario, no
 * JavaScript, opens straight from the CI artifact) and {@code summary.md} (for the CI job summary).
 */
public final class ChaosReport {

    private static final String CSS = """
            body{font-family:system-ui,-apple-system,"Segoe UI",sans-serif;margin:0;color:#1f2937;background:#f6f7f9}
            header{background:#111827;color:#fff;padding:24px 40px}
            header h1{margin:0 0 6px;font-size:24px}
            header p{margin:0;color:#cbd5e1;font-size:14px}
            main{padding:24px 40px;max-width:1200px}
            section{background:#fff;border:1px solid #e5e7eb;border-radius:10px;padding:20px 24px;margin:0 0 20px}
            h2{margin:0 0 4px;font-size:19px}
            .fault{color:#4b5563;margin:0 0 14px;font-size:14px}
            .badge{display:inline-block;border-radius:999px;padding:2px 10px;font-size:12px;font-weight:600;margin-left:8px;vertical-align:middle}
            .pass{background:#dcfce7;color:#166534}.fail{background:#fee2e2;color:#991b1b}
            table{border-collapse:collapse;width:100%;font-size:13px;margin:10px 0}
            th,td{text-align:left;padding:6px 8px;border-bottom:1px solid #eef0f3;vertical-align:top}
            th{background:#f3f4f6;font-weight:600}
            td.num,th.num{text-align:right;font-variant-numeric:tabular-nums}
            .ok{color:#166534;font-weight:600}.bad{color:#991b1b;font-weight:600}
            .legend{font-size:12px;color:#4b5563;margin:4px 0 0}
            .legend span{display:inline-block;width:10px;height:10px;border-radius:2px;margin:0 4px 0 12px;vertical-align:middle}
            .tiles{display:flex;gap:12px;margin:0 0 20px;flex-wrap:wrap}
            .tile{background:#fff;border:1px solid #e5e7eb;border-radius:10px;padding:12px 18px;min-width:150px}
            .tile b{display:block;font-size:24px}.tile small{color:#6b7280}
            """;

    private static final String CONFIRMED = "#2f855a";
    private static final String ACCEPTED = "#d69e2e";
    private static final String FAILED = "#c53030";
    private static final String OTHER = "#718096";

    private ChaosReport() {
    }

    public static void write(Path resultsDir, Path reportDir) throws IOException {
        List<ScenarioResult> results = Results.readAll(resultsDir);
        Files.createDirectories(reportDir);
        Files.writeString(reportDir.resolve("index.html"), html(results), StandardCharsets.UTF_8);
        Files.writeString(reportDir.resolve("summary.md"), markdown(results), StandardCharsets.UTF_8);
    }

    static String html(List<ScenarioResult> results) {
        StringBuilder out = new StringBuilder("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\">"
                + "<title>Chaos report</title><style>" + CSS + "</style></head><body>");
        out.append("<header><h1>Chaos and resilience report</h1><p>Each scenario: steady order load, a fault on one"
                + " dependency, then recovery. Checked afterwards: the hypotheses of the scenario and the data invariants.</p></header><main>");
        long passed = results.stream().filter(ScenarioResult::passed).count();
        long checks = results.stream().mapToLong(r -> r.checks().size()).sum();
        long checksPassed = results.stream().flatMap(r -> r.checks().stream()).filter(Check::passed).count();
        int requests = results.stream().flatMap(r -> r.phases().stream()).mapToInt(PhaseStats::requests).sum();
        out.append("<div class=\"tiles\">")
                .append(tile(passed + " / " + results.size(), "scenarios passed"))
                .append(tile(checksPassed + " / " + checks, "checks held"))
                .append(tile(String.format(Locale.ROOT, "%,d", requests), "requests sent"))
                .append("</div>");
        for (ScenarioResult r : results) {
            section(out, r);
        }
        return out.append("</main></body></html>").toString();
    }

    private static String tile(String number, String label) {
        return "<div class=\"tile\"><b>" + escape(number) + "</b><small>" + escape(label) + "</small></div>";
    }

    private static void section(StringBuilder out, ScenarioResult r) {
        out.append("<section id=\"").append(escape(r.id())).append("\"><h2>").append(escape(r.title()))
                .append("<span class=\"badge ").append(r.passed() ? "pass\">PASSED" : "fail\">FAILED").append("</span></h2>")
                .append("<p class=\"fault\">Fault: ").append(escape(r.fault())).append(" · ").append(r.ordersPerSecond())
                .append(" orders/s · fault from ").append(seconds(r.faultStartMillis())).append(" to ")
                .append(seconds(r.faultEndMillis())).append(" · recovery: ")
                .append(r.recoveryMillis() < 0 ? "not recovered" : r.recoveryMillis() == 0 ? "immediate" : r.recoveryMillis() + " ms")
                .append("</p>");
        out.append(chart(r));
        out.append("<table><tr><th>Phase</th><th>Requests</th><th class=\"num\">Sent</th><th class=\"num\">OK</th>"
                + "<th class=\"num\">202 later</th><th class=\"num\">409</th><th class=\"num\">503</th><th class=\"num\">Other</th>"
                + "<th class=\"num\">p50 ms</th><th class=\"num\">p95 ms</th><th class=\"num\">max ms</th><th class=\"num\">p95 of 503 ms</th></tr>");
        for (PhaseStats p : r.phases()) {
            out.append("<tr><td>").append(p.phase()).append("</td><td>").append(p.kind()).append("</td>")
                    .append(num(p.requests())).append(num(p.confirmed())).append(num(p.accepted())).append(num(p.rejected()))
                    .append(num(p.failed())).append(num(p.other())).append(num(p.p50Millis())).append(num(p.p95Millis()))
                    .append(num(p.maxMillis())).append(num(p.failedP95Millis())).append("</tr>");
        }
        out.append("</table><table><tr><th></th><th>Check</th><th>Observed</th></tr>");
        for (Check c : r.checks()) {
            out.append("<tr><td class=\"").append(c.passed() ? "ok\">✔" : "bad\">✘").append("</td><td>")
                    .append(c.kind().equals("invariant") ? "Invariant: " : "").append(escape(c.text())).append("</td><td>")
                    .append(escape(c.observed())).append("</td></tr>");
        }
        out.append("</table><p class=\"legend\">Final orders: ").append(escape(r.ordersByStatus().toString()))
                .append(" · charge requests ").append(r.chargeAttempts()).append(", charges captured ").append(r.charges());
        List<ScenarioResult.TimedEvent> circuit = r.events().stream().filter(e -> "circuit".equals(e.type())).toList();
        if (!circuit.isEmpty()) {
            out.append(" · circuit: ");
            for (ScenarioResult.TimedEvent e : circuit) {
                out.append(escape(e.dependency())).append(' ').append(escape(e.detail())).append(" at ")
                        .append(seconds(e.atMillis())).append("; ");
            }
        }
        out.append("</p></section>");
    }

    /** Stacked bars of the order answers per second, with the fault window shaded. */
    static String chart(ScenarioResult r) {
        int width = 1000;
        int height = 160;
        int left = 30;
        int bottom = 20;
        int seconds = (int) Math.ceil(r.totalMillis() / 1000.0);
        double barWidth = (width - left) / (double) seconds;
        int max = Math.max(1, r.timeline().stream().mapToInt(row -> row[1] + row[2] + row[3] + row[4]).max().orElse(1));
        double scale = (height - bottom - 10) / (double) max;
        StringBuilder svg = new StringBuilder("<svg viewBox=\"0 0 " + width + " " + height + "\" width=\"100%\" role=\"img\""
                + " aria-label=\"Order answers per second\">");
        double faultX = left + r.faultStartMillis() / 1000.0 * barWidth;
        double faultW = (r.faultEndMillis() - r.faultStartMillis()) / 1000.0 * barWidth;
        svg.append(String.format(Locale.ROOT, "<rect x=\"%.1f\" y=\"0\" width=\"%.1f\" height=\"%d\" fill=\"#fde68a\" opacity=\"0.35\"/>",
                faultX, faultW, height - bottom));
        svg.append(String.format(Locale.ROOT, "<text x=\"%.1f\" y=\"12\" font-size=\"11\" fill=\"#92400e\">fault</text>", faultX + 4));
        for (int[] row : r.timeline()) {
            double x = left + row[0] * barWidth + 1;
            double y = height - bottom;
            String[] colours = {CONFIRMED, ACCEPTED, FAILED, OTHER};
            for (int k = 1; k <= 4; k++) {
                double h = row[k] * scale;
                if (h <= 0) {
                    continue;
                }
                y -= h;
                svg.append(String.format(Locale.ROOT, "<rect x=\"%.1f\" y=\"%.1f\" width=\"%.1f\" height=\"%.1f\" fill=\"%s\"/>",
                        x, y, barWidth - 2, h, colours[k - 1]));
            }
        }
        for (int s = 0; s <= seconds; s += 2) {
            svg.append(String.format(Locale.ROOT, "<text x=\"%.1f\" y=\"%d\" font-size=\"10\" fill=\"#6b7280\">%ds</text>",
                    left + s * barWidth, height - 5, s));
        }
        svg.append(String.format(Locale.ROOT, "<text x=\"0\" y=\"%d\" font-size=\"10\" fill=\"#6b7280\">%d/s</text>", 18, max));
        svg.append("</svg><p class=\"legend\">Order answers per second:<span style=\"background:" + CONFIRMED
                + "\"></span>201 confirmed<span style=\"background:" + ACCEPTED + "\"></span>202 outcome later<span style=\"background:"
                + FAILED + "\"></span>503 not now<span style=\"background:" + OTHER + "\"></span>other</p>");
        return svg.toString();
    }

    static String markdown(List<ScenarioResult> results) {
        StringBuilder md = new StringBuilder("## Chaos scenarios\n\n| Scenario | Result | Orders OK during the fault |"
                + " Recovery after the fault | Checks |\n|---|---|---|---|---|\n");
        for (ScenarioResult r : results) {
            PhaseStats fault = r.phases().stream().filter(p -> p.phase().equals("fault") && p.kind().equals("order"))
                    .findFirst().orElse(null);
            long ok = r.checks().stream().filter(Check::passed).count();
            md.append("| ").append(r.title()).append(" | ").append(r.passed() ? "passed" : "**FAILED**").append(" | ")
                    .append(fault == null ? "-" : fault.confirmed() + " of " + fault.requests()).append(" | ")
                    .append(r.recoveryMillis() < 0 ? "not recovered" : r.recoveryMillis() + " ms").append(" | ")
                    .append(ok).append(" / ").append(r.checks().size()).append(" |\n");
        }
        for (ScenarioResult r : results) {
            for (Check c : r.checks()) {
                if (!c.passed()) {
                    md.append("\n- **").append(r.id()).append("**: ").append(c.text()).append(": ").append(c.observed());
                }
            }
        }
        return md.append('\n').toString();
    }

    private static String num(long value) {
        return "<td class=\"num\">" + value + "</td>";
    }

    private static String seconds(long millis) {
        return String.format(Locale.ROOT, "%.1f s", millis / 1000.0);
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
