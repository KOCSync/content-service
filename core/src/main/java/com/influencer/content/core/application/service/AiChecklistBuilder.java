package com.influencer.content.core.application.service;

import com.influencer.content.core.domain.model.DraftAiReview.Criterion;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Mô tả nhiệm vụ + brand guideline (chữ tự do) → danh sách tiêu chí cho AI: mỗi dòng / gạch đầu dòng 1 tiêu chí,
 * dòng dài quá 300 ký tự tách theo câu. Bỏ trùng, bỏ dòng quá ngắn.
 */
final class AiChecklistBuilder {

    static final int MAX_TEXT = 300;          // koc-scoring: text tiêu chí <= 300 ký tự
    static final int MAX_PER_GROUP = 10;
    static final int MIN_TEXT = 3;
    static final String GROUP_TASK = "task";
    static final String GROUP_GUIDELINE = "guideline";

    private static final Pattern BULLET = Pattern.compile("^\\s*(?:[-*•+–—]|\\d{1,2}[.)]|[a-zA-Z][.)])\\s+");
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?;])\\s+");

    private AiChecklistBuilder() {
    }

    static List<Criterion> build(String taskDescription, String brandGuidelines) {
        List<Criterion> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        add(out, seen, "T", GROUP_TASK, taskDescription);
        add(out, seen, "G", GROUP_GUIDELINE, brandGuidelines);
        return out;
    }

    private static void add(List<Criterion> out, Set<String> seen, String prefix, String group, String text) {
        int n = 0;
        for (String line : lines(text)) {
            if (n >= MAX_PER_GROUP) {
                return;
            }
            String key = line.toLowerCase(Locale.ROOT);
            if (seen.add(key)) {
                out.add(new Criterion(prefix + (++n), group, line));
            }
        }
    }

    static List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return out;
        }
        for (String raw : text.split("\\r?\\n")) {
            String line = BULLET.matcher(raw).replaceFirst("").replaceAll("\\s+", " ").strip();
            if (line.length() < MIN_TEXT) {
                continue;
            }
            if (line.length() <= MAX_TEXT) {
                out.add(line);
                continue;
            }
            StringBuilder chunk = new StringBuilder();
            for (String sentence : SENTENCE_END.split(line)) {
                if (chunk.length() > 0 && chunk.length() + 1 + sentence.length() > MAX_TEXT) {
                    out.add(chunk.toString());
                    chunk.setLength(0);
                }
                if (sentence.length() > MAX_TEXT) {
                    sentence = sentence.substring(0, MAX_TEXT - 1).strip() + "…";
                }
                chunk.append(chunk.length() > 0 ? " " : "").append(sentence);
            }
            if (chunk.length() >= MIN_TEXT) {
                out.add(chunk.toString());
            }
        }
        return out;
    }
}
