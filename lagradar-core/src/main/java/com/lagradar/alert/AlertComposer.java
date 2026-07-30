/*
 * Copyright 2026 the Lag Radar authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.lagradar.alert;

import com.lagradar.LagRadar;
import com.lagradar.config.LagRadarConfig;
import com.lagradar.hotspot.Contributor;
import com.lagradar.hotspot.ContributorType;
import com.lagradar.hotspot.Reason;
import com.lagradar.incident.Incident;
import com.lagradar.text.Glyphs;
import com.lagradar.text.LrColor;
import com.lagradar.text.LrText;
import com.lagradar.text.Palette;
import com.lagradar.text.Texts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Turns an incident into a message worth reading.
 *
 * <p>The requirement this class exists to satisfy is that an alert must <em>explain</em>
 * rather than announce. "Server lag detected" tells an admin nothing they did not
 * already know from playing on their own server. A useful alert answers: how bad,
 * since when, what looks suspicious, and what to do next.
 *
 * <p>The suspicion line is conditional. When nothing clears the evidence bar the
 * alert says so plainly and prints no coordinates, because pointing an admin at an
 * innocent build is worse than admitting uncertainty.
 */
public final class AlertComposer {

    private final LagRadarConfig config;

    public AlertComposer(LagRadarConfig config) {
        this.config = config;
    }

    public AlertMessage compose(
            Incident incident,
            List<Contributor> contributors,
            AlertMessage.AlertKind kind,
            long nowMillis) {
        return switch (kind) {
            case RESOLVED -> resolved(incident, nowMillis);
            case OPENED, ESCALATED -> active(incident, contributors, kind, nowMillis);
        };
    }

    private AlertMessage active(
            Incident incident,
            List<Contributor> contributors,
            AlertMessage.AlertKind kind,
            long nowMillis) {
        LrColor severityColor = Palette.forSeverity(incident.peakSeverity());
        List<LrText> lines = new ArrayList<>(6);

        String verb = kind == AlertMessage.AlertKind.ESCALATED ? "worsened" : "degraded";
        lines.add(LrText.concat(
                prefix(),
                LrText.of(incident.peakSeverity().displayName().toUpperCase(Locale.ROOT), severityColor).bold(),
                LrText.of(" " + Glyphs.dash() + " performance " + verb + " ", LrColor.WHITE),
                LrText.of(Texts.durationText(incident.duration(nowMillis)) + " ago", LrColor.WHITE)));

        lines.add(LrText.concat(
                LrText.of("  MSPT ", LrColor.GRAY),
                LrText.of(Texts.decimalText(incident.msptMean()) + "ms", Palette.forMspt(incident.msptMean())),
                LrText.of("  " + Glyphs.middot() + "  TPS ", LrColor.GRAY),
                LrText.of(Texts.decimalText(incident.tpsMin()), Palette.forTps(incident.tpsMin())),
                LrText.of("  " + Glyphs.middot() + "  peak ", LrColor.GRAY),
                LrText.of(Texts.decimalText(incident.msptPeak()) + "ms", LrColor.GRAY)));

        addSuspicion(lines, contributors);

        lines.add(LrText.concat(
                LrText.of("  Investigate: ", LrColor.GRAY),
                LrText.of("/lagradar hotspots", LrColor.AQUA)
                        .runOnClick("/lagradar hotspots")
                        .hover("Show ranked suspicious areas")));

        return AlertMessage.of(incident.peakSeverity(), kind, LrText.lines(lines));
    }

    /**
     * Adds the suspicion lines, or an honest disclaimer when there is nothing to say.
     */
    /**
     * Confidence an alert requires before it will name something.
     *
     * <p>Higher than the bar for {@code /lagradar hotspots}, deliberately. A list an
     * admin chose to open can afford to show weak candidates with their grades
     * attached; an unsolicited alert interrupting them cannot, because a weakly
     * supported name reads as an accusation and sends them somewhere pointless.
     */
    private static final double ALERT_NAMING_THRESHOLD = 0.5;

    /**
     * How close a second suspect must be to the leader to be worth mentioning.
     *
     * <p>When one contributor clearly leads, listing a distant runner-up is not extra
     * information — it is an accusation the evidence does not support. The case that
     * motivated this: with the heap thrashing at 94% and 28% GC time, a long-standing
     * item pile also cleared the naming threshold and got listed underneath. Every
     * word of it was true, and it would still have sent someone to the wrong place.
     *
     * <p>A genuinely comparable second suspect still appears, which is the point.
     */
    private static final double RELEVANCE_MARGIN = 0.70;

    private void addSuspicion(List<LrText> lines, List<Contributor> contributors) {
        List<Contributor> named = contributors.stream()
                .filter(contributor -> contributor.type() != ContributorType.UNKNOWN)
                .filter(contributor -> contributor.confidence() >= ALERT_NAMING_THRESHOLD)
                .filter(AlertComposer::nameableInAnAlert)
                .toList();

        double leader = named.isEmpty() ? 0.0 : named.get(0).confidence();
        List<Contributor> credible = named.stream()
                .filter(contributor -> contributor.confidence() >= leader * RELEVANCE_MARGIN)
                .limit(2)
                .toList();

        if (credible.isEmpty()) {
            // No coordinates, no names. Naming a suspect we cannot support would
            // send the admin somewhere pointless and cost them their evening.
            lines.add(LrText.of("  No clear contributor yet " + Glyphs.dash() + " nothing in the world stands out",
                    LrColor.GRAY));
            lines.add(LrText.of("  The cost may be in code rather than in a location", LrColor.DARK_GRAY));
            return;
        }

        boolean first = true;
        for (Contributor contributor : credible) {
            lines.add(LrText.concat(
                    LrText.of(first ? "  Most suspicious: " : "  Also elevated: ", LrColor.GRAY),
                    LrText.of(contributor.title(), Palette.forConfidence(contributor.confidence()))));
            first = false;

            contributor.reasons().stream().findFirst().ifPresent(reason ->
                    lines.add(LrText.concat(
                            LrText.of("    " + Glyphs.arrow(), LrColor.DARK_GRAY),
                            LrText.of(reason.text(), Palette.forEvidence(reason.grade())),
                            LrText.of("  [" + reason.grade().label() + "]", LrColor.DARK_GRAY)
                                    .hover(reason.grade().explanation()))));
        }
    }

    /**
     * Whether a contributor may be named in an unsolicited alert.
     *
     * <p>A <b>place</b> requires temporal evidence. Knowing an area holds a great deal
     * is knowing where the load lives, not that it has anything to do with <em>this</em>
     * slowdown — and a farm that has stood for months usually does not. Without a
     * timing link, naming coordinates in an alert is an accusation dressed as a
     * measurement, and the admin loses an evening to it.
     *
     * <p>Non-spatial contributors are exempt because their observed evidence is itself
     * about a change: the heap filled up, GC time rose, chunk churn climbed. That is a
     * statement about what altered, not merely what exists.
     *
     * <p>{@code /lagradar hotspots} still lists everything with its grades attached.
     * A screen an admin chose to open can afford nuance; an interruption cannot.
     */
    private static boolean nameableInAnAlert(Contributor contributor) {
        return !contributor.type().isSpatial() || contributor.hasCorrelatedEvidence();
    }

    private AlertMessage resolved(Incident incident, long nowMillis) {
        LrText body = LrText.lines(
                LrText.concat(
                        prefix(),
                        LrText.of("Recovered", LrColor.GREEN).bold(),
                        LrText.of(" " + Glyphs.dash() + " performance is back to normal", LrColor.WHITE)),
                LrText.concat(
                        LrText.of("  Lasted ", LrColor.GRAY),
                        LrText.of(Texts.durationText(incident.duration(nowMillis)), LrColor.WHITE),
                        LrText.of("  " + Glyphs.middot() + "  peak ", LrColor.GRAY),
                        LrText.of(Texts.decimalText(incident.msptPeak()) + "ms", LrColor.WHITE),
                        LrText.of("  " + Glyphs.middot() + "  recorded as ", LrColor.GRAY),
                        LrText.of(incident.reference(), LrColor.AQUA)
                                .runOnClick("/lagradar incidents " + incident.id())
                                .hover("View the full incident record")));

        return AlertMessage.of(com.lagradar.detect.Severity.OK,
                AlertMessage.AlertKind.RESOLVED, body);
    }

    private static LrText prefix() {
        return LrText.of("[" + LagRadar.NAME + "] ", LrColor.AQUA);
    }

    /** Reason text for a webhook or log line, with grades kept intact. */
    public static String plainReasons(Contributor contributor) {
        StringBuilder sb = new StringBuilder();
        for (Reason reason : contributor.reasons()) {
            sb.append("  - ").append(reason.text())
                    .append(" [").append(reason.grade().label()).append("]\n");
        }
        return sb.toString();
    }
}
