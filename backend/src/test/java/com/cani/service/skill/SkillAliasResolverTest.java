package com.cani.service.skill;

import com.cani.entity.Skill;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("SkillAliasResolver Unit Tests")
class SkillAliasResolverTest {

    private final Skill phucVu = Skill.builder().skillId(UUID.randomUUID()).name("Phục vụ bàn").isActive(true).build();
    private final Skill phaChe = Skill.builder().skillId(UUID.randomUUID()).name("Pha chế (Bartender/Barista)").isActive(true).build();
    private final Skill leTan = Skill.builder().skillId(UUID.randomUUID()).name("Lễ tân / Check-in").isActive(true).build();
    private final Skill amThanh = Skill.builder().skillId(UUID.randomUUID()).name("Kỹ thuật âm thanh - ánh sáng").isActive(true).build();
    private final Skill pgPb = Skill.builder().skillId(UUID.randomUUID()).name("PG / PB").isActive(true).build();

    private final List<Skill> taxonomy = List.of(phucVu, phaChe, leTan, amThanh, pgPb);
    private final SkillAliasResolver resolver = new SkillAliasResolver(null);

    @Test
    @DisplayName("Khớp chính xác tên gốc trước ngoặc đơn hoặc dấu gạch chéo (Pha chế -> Pha chế (Bartender/Barista))")
    void resolveActiveSkill_matchesPrimarySegmentBeforeParenthesesOrSlash() {
        Optional<Skill> matchedPhaChe = resolver.resolveActiveSkill("Pha chế", taxonomy);
        assertTrue(matchedPhaChe.isPresent());
        assertEquals(phaChe.getSkillId(), matchedPhaChe.get().getSkillId());

        Optional<Skill> matchedLeTan = resolver.resolveActiveSkill("Lễ tân", taxonomy);
        assertTrue(matchedLeTan.isPresent());
        assertEquals(leTan.getSkillId(), matchedLeTan.get().getSkillId());
    }

    @Test
    @DisplayName("Khớp alias theo ranh giới từ và không match nhầm khi có cụm phủ định")
    void resolveActiveSkill_respectsWordBoundaryAndNegationGuard() {
        Optional<Skill> matchedWaiter = resolver.resolveActiveSkill("Nhân viên chạy bàn VIP", taxonomy);
        assertTrue(matchedWaiter.isPresent());
        assertEquals(phucVu.getSkillId(), matchedWaiter.get().getSkillId());

        // Không match nhầm 'pg' bên trong từ 'jpg'
        Optional<Skill> falsePg = resolver.resolveActiveSkill("Chụp ảnh jpg sự kiện", taxonomy);
        assertTrue(falsePg.isEmpty());

        // Chặn cụm phủ định
        Optional<Skill> negated = resolver.resolveActiveSkill("Hỗ trợ không cần âm thanh", taxonomy);
        assertTrue(negated.isEmpty());
    }

    @Test
    @DisplayName("Trả về rỗng với công việc phổ thông ngoài Taxonomy")
    void resolveActiveSkill_unmatchedGeneralRoleReturnsEmpty() {
        assertTrue(resolver.resolveActiveSkill("Phát tờ rơi khai trương", taxonomy).isEmpty());
    }
}
