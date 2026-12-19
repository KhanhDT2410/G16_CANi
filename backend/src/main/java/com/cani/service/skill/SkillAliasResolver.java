package com.cani.service.skill;

import com.cani.entity.Skill;
import com.cani.repository.SkillRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Single Source of Truth ánh xạ tên vị trí/kỹ năng (tiếng Việt & tiếng Anh) sang Skill chuẩn đang active.
 * Dùng chung cho: EoEventService (tự động gắn performedSkillId khi tạo ca), SkillVerificationService, và SkillProgressionService.
 */
@Component
public class SkillAliasResolver {

    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");
    private static final Pattern NEGATION_GUARD = Pattern.compile("(?<![a-z0-9])(khong can|khong yeu cau|khong phai)(?![a-z0-9])");

    private static final Map<String, String> ALIAS_HINTS = buildAliasHints();

    private final SkillRepository skillRepository;

    @Autowired
    public SkillAliasResolver(@Autowired(required = false) SkillRepository skillRepository) {
        this.skillRepository = skillRepository;
    }

    private static Map<String, String> buildAliasHints() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("phuc vu ban", "phuc vu ban");
        map.put("phuc vu tiec", "phuc vu ban");
        map.put("phuc vu", "phuc vu ban");
        map.put("chay ban", "phuc vu ban");
        map.put("waiter", "phuc vu ban");
        map.put("waitress", "phuc vu ban");

        map.put("phu bep", "phu bep");
        map.put("kitchen", "phu bep");

        map.put("pha che", "pha che");
        map.put("bartender", "pha che");
        map.put("barista", "pha che");

        map.put("thu ngan", "thu ngan");
        map.put("cashier", "thu ngan");

        map.put("le tan", "le tan");
        map.put("check in", "le tan");
        map.put("checkin", "le tan");
        map.put("don khach", "le tan");

        map.put("dieu phoi su kien", "dieu phoi su kien");
        map.put("dieu phoi", "dieu phoi su kien");
        map.put("coordinator", "dieu phoi su kien");

        map.put("ky thuat am thanh", "ky thuat am thanh");
        map.put("am thanh", "ky thuat am thanh");
        map.put("anh sang", "ky thuat am thanh");
        map.put("sound", "ky thuat am thanh");
        map.put("lighting", "ky thuat am thanh");

        map.put("bao ve", "bao ve");
        map.put("an ninh", "bao ve");
        map.put("security", "bao ve");

        map.put("hau can", "hau can");
        map.put("setup", "hau can");
        map.put("logistics", "hau can");

        map.put("pg", "pg / pb");
        map.put("pb", "pg / pb");

        map.put("an toan ve sinh thuc pham", "an toan ve sinh thuc pham");
        map.put("atvstp", "an toan ve sinh thuc pham");
        return Map.copyOf(map);
    }

    public static String normalizeText(String raw) {
        if (raw == null) {
            return "";
        }
        String nfd = Normalizer.normalize(raw.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        String noDiacritics = DIACRITICS.matcher(nfd).replaceAll("").replace('đ', 'd');
        return noDiacritics.replaceAll("[^a-z0-9\\s]", " ").replaceAll("\\s+", " ").trim();
    }

    public Optional<Skill> resolveActiveSkill(String rawName) {
        if (rawName == null || rawName.isBlank() || skillRepository == null) {
            return Optional.empty();
        }
        List<Skill> activeSkills = skillRepository.findByIsActiveTrue();
        return resolveActiveSkill(rawName, activeSkills);
    }

    public Optional<Skill> resolveActiveSkill(String rawName, List<Skill> activeSkills) {
        String normalizedInput = normalizeText(rawName);
        if (normalizedInput.isBlank() || activeSkills == null || activeSkills.isEmpty()) {
            return Optional.empty();
        }

        // 1. Khớp chính xác 100% tên kỹ năng chuẩn sau chuẩn hóa
        for (Skill skill : activeSkills) {
            if (skill == null || skill.getName() == null) {
                continue;
            }
            if (normalizeText(skill.getName()).equals(normalizedInput)) {
                return Optional.of(skill);
            }
        }

        // 2. Khớp chính xác phần tên gốc trước dấu '(' hoặc '/' (vd: "Pha chế" -> "Pha chế (Bartender/Barista)")
        for (Skill skill : activeSkills) {
            if (skill == null || skill.getName() == null) {
                continue;
            }
            String primarySegment = extractPrimarySegment(skill.getName());
            if (!primarySegment.isBlank() && primarySegment.equals(normalizedInput)) {
                return Optional.of(skill);
            }
        }

        // Chặn khớp nhầm alias nếu chuỗi chứa cụm phủ định (vd: "không cần âm thanh")
        if (NEGATION_GUARD.matcher(normalizedInput).find()) {
            return Optional.empty();
        }

        // 3. Khớp theo bảng alias có kiểm soát ranh giới từ (word-boundary)
        for (Map.Entry<String, String> entry : ALIAS_HINTS.entrySet()) {
            String alias = entry.getKey();
            if (matchesWholePhrase(normalizedInput, alias)) {
                String hintNorm = normalizeText(entry.getValue());
                Optional<Skill> matched = activeSkills.stream()
                        .filter(s -> s != null && s.getName() != null && normalizeText(s.getName()).contains(hintNorm))
                        .findFirst();
                if (matched.isPresent()) {
                    return matched;
                }
            }
        }

        return Optional.empty();
    }

    private static String extractPrimarySegment(String rawSkillName) {
        if (rawSkillName == null) {
            return "";
        }
        String head = rawSkillName.split("[/(]", 2)[0];
        return normalizeText(head);
    }

    private static boolean matchesWholePhrase(String normalizedText, String normalizedPhrase) {
        if (normalizedText.equals(normalizedPhrase)) {
            return true;
        }
        Pattern wordBoundary = Pattern.compile("(?<![a-z0-9])" + Pattern.quote(normalizedPhrase) + "(?![a-z0-9])");
        return wordBoundary.matcher(normalizedText).find();
    }
}
