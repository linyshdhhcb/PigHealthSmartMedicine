package com.linyi.pighealth.ai.service;

import com.linyi.pighealth.ai.vo.PortalAnswer;
import com.linyi.pighealth.ai.vo.PortalAnswer.Reference;
import com.linyi.pighealth.ai.worker.AnswerEvidence;
import com.linyi.pighealth.knowledge.vo.PublicCatalogEntry;
import com.linyi.pighealth.knowledge.vo.PublicPassage;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Only visitor cards and reviewed public excerpts can enter this evidence set. */
record PortalEvidence(List<Source> sources) {
    record Source(Reference reference, String text) {}

    private static final Pattern UNSUPPORTED = Pattern.compile(
            "https?[:：]|www\\.|[<>\\[\\]【】]|\\p{Cf}|\\d{7}|处方如下|确诊为|诊断为|患有|建议使用|建议用药|"
            + "推荐使用|口服(?!液)|肌注|静注|注射给药|每公斤|每天\\d|每日\\d|连用|疗程|"
            + "[零一二三四五六七八九十百千万两半\\d](?:毫[克升]|克|升|片|针|次|滴|mg|ml|g|kg|iu|μg)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CITATION = Pattern.compile("\\[K[1-6]]");
    private static final Pattern END = Pattern.compile("\\[K[1-6]][。！？.!?]?$");
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");
    private static final List<String> FOCUS = List.of(
            "表现", "症状", "观察", "记录", "原因", "预防", "区别", "比较", "对比", "注意", "核对", "标签",
            "吃奶", "采食", "饮水", "精神", "颜色", "危害", "时间", "说明书", "保存", "贮藏", "有效期", "休药期", "处方", "风险", "就医", "兽医", "含义");

    static PortalEvidence collect(List<PublicCatalogEntry> cards, List<PublicPassage> passages) {
        var sources = new ArrayList<Source>();
        for (var card : cards) {
            var ref = new Reference(card.kind(), card.slug(), card.title(), "K" + (sources.size() + 1));
            sources.add(new Source(ref, card.title() + "\n" + card.summary() + "\n" + card.cautions()));
        }
        for (var hit : passages) {
            String title = hit.title() + " · 第" + hit.revision() + "版 · 片段" + (hit.ordinal() + 1);
            var ref = new Reference("PUBLICATION", hit.buildId() + "/" + hit.chunkId(), title,
                    "K" + (sources.size() + 1));
            sources.add(new Source(ref, title + "\n" + hit.body()));
        }
        return new PortalEvidence(List.copyOf(sources));
    }

    // Reconstruct the subject from public text. No arbitrary user tokens, IDs or prior turns go to a provider.
    String intent(String query) {
        var focus = FOCUS.stream().filter(query::contains).limit(3).collect(Collectors.joining("、"));
        var topics = new ArrayList<String>();
        for (var source : sources) {
            String subject = source.reference().title();
            if ("PUBLICATION".equals(source.reference().kind())) {
                subject = publicTerm(source.text(), query);
                if (subject.isEmpty()) continue;
            }
            if (!topics.contains(subject)) topics.add(subject);
        }
        return "请简述" + (topics.isEmpty() ? "所给公开资料" : String.join("、", topics))
                + "的" + (focus.isEmpty() ? "含义与阅读提示" : focus + "要点") + "。";
    }

    private static String publicTerm(String text, String query) {
        for (int size = Math.min(12, query.length()); size >= 2; size--) {
            for (int i = 0; i <= query.length() - size; i++) {
                int start = text.indexOf(query.substring(i, i + size));
                if (start < 0) continue;
                String term = text.substring(start, start + size);
                if (term.codePoints().allMatch(Character::isLetter)) return term;
            }
        }
        return "";
    }

    PortalAnswer readingGuide() {
        String body = sources.stream().map(source -> "[" + source.reference().key() + "] "
                + ("PUBLICATION".equals(source.reference().kind()) ? source.reference().title() + "（点击下方依据查阅原文）" : source.text()))
                .collect(Collectors.joining("\n\n"));
        return new PortalAnswer(body, sources.stream().map(Source::reference).toList(), PortalAnswer.Mode.RETRIEVAL);
    }

    // A cheap rejection check for unrelated citations. It cannot establish factual correctness.
    private boolean supported(String line) {
        if (!END.matcher(line).find()) return false;
        String text = CITATION.matcher(line).replaceAll("");
        var cited = sources.stream().filter(s -> line.contains("[" + s.reference().key() + "]")).toList();
        if (NUMBER.matcher(text).results().anyMatch(n -> cited.stream().noneMatch(s -> s.text().contains(n.group()))))
            return false;
        for (var source : cited) {
            int shared = 0;
            for (int i = 1; i < text.length() && shared < 2; i++) {
                if (Character.isLetter(text.charAt(i - 1)) && Character.isLetter(text.charAt(i))
                        && source.text().contains(text.substring(i - 1, i + 1))) shared++;
            }
            if (shared < 2) return false;
        }
        return !cited.isEmpty();
    }

    PortalAnswer validate(String answer, int count) {
        if (AnswerEvidence.refusal(answer, count, false) != null || answer.length() > 1200) return readingGuide();
        String plain = Normalizer.normalize(CITATION.matcher(answer).replaceAll(""), Normalizer.Form.NFKC)
                .replaceAll("[\\s\\p{Z}]+", "");
        var lines = answer.split("\\R");
        if (UNSUPPORTED.matcher(plain.replace("最后一次", "最后")).find() || lines.length > 3) return readingGuide();
        for (String line : lines) {
            if (!supported(line.strip())) return readingGuide();
        }
        var used = sources.stream().limit(count).map(Source::reference)
                .filter(ref -> answer.contains("[" + ref.key() + "]")).toList();
        return new PortalAnswer(answer.strip(), used, PortalAnswer.Mode.GENERATED);
    }
}
