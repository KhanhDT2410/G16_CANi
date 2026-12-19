import 'package:flutter/material.dart';

import 'package:cani/features/skill_verification/models/skill_models.dart';
import 'skill_hub_theme.dart';

class SkillStatsRow extends StatelessWidget {
  final int totalSp;
  final List<WorkerSkillItem> mySkills;
  final List<WorkerSkillPointModel> skillPoints;

  const SkillStatsRow({
    super.key,
    required this.totalSp,
    required this.mySkills,
    this.skillPoints = const [],
  });

  int _resolveTotalUniqueSkills() {
    final linkedIds = <String>{for (final s in mySkills) s.skillId};
    final linkedNames = <String>{for (final s in mySkills) s.skillName.trim().toLowerCase()};
    final unlinkedCount = skillPoints.where((p) {
      if (p.skillId != null) return !linkedIds.contains(p.skillId);
      return !linkedNames.contains(p.jobType.trim().toLowerCase());
    }).length;
    return mySkills.length + unlinkedCount;
  }

  @override
  Widget build(BuildContext context) {
    final int activeCount = _resolveTotalUniqueSkills();
    final int verifiedCount = mySkills
        .where((s) => (s.isTier2AiVerified && !s.isExpired) || s.isTier3PlatformProven)
        .length;

    return Row(
      children: [
        _buildStatCard(
          label: 'Tổng điểm kỹ năng',
          value: '$totalSp điểm',
          icon: Icons.bolt_rounded,
          iconColor: SkillHubColors.ctaHover,
          bgColor: SkillHubColors.infoBg,
        ),
        const SizedBox(width: 10),
        _buildStatCard(
          label: 'Kỹ năng hồ sơ',
          value: '$activeCount',
          icon: Icons.checklist_rounded,
          iconColor: SkillHubColors.textPrimary,
          bgColor: SkillHubColors.surfaceTint,
        ),
        const SizedBox(width: 10),
        _buildStatCard(
          label: 'Đã xác minh',
          value: '$verifiedCount',
          icon: Icons.verified_rounded,
          iconColor: SkillHubColors.successText,
          bgColor: SkillHubColors.successBg,
        ),
      ],
    );
  }

  Widget _buildStatCard({
    required String label,
    required String value,
    required IconData icon,
    required Color iconColor,
    required Color bgColor,
  }) {
    return Expanded(
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 12),
        decoration: BoxDecoration(
          color: SkillHubColors.surface,
          borderRadius: BorderRadius.circular(14),
          border: Border.all(color: SkillHubColors.borderSoft),
          boxShadow: const [
            BoxShadow(
              color: Color(0x0803045E),
              blurRadius: 8,
              offset: Offset(0, 2),
            ),
          ],
        ),
        child: Column(
          children: [
            Container(
              padding: const EdgeInsets.all(6),
              decoration: BoxDecoration(color: bgColor, shape: BoxShape.circle),
              child: Icon(icon, color: iconColor, size: 18),
            ),
            const SizedBox(height: 6),
            Text(
              value,
              style: const TextStyle(
                fontFamily: 'Inter',
                fontSize: 14,
                fontWeight: FontWeight.w800,
                color: SkillHubColors.textPrimary,
              ),
            ),
            const SizedBox(height: 2),
            Text(
              label,
              style: const TextStyle(
                fontSize: 10,
                fontWeight: FontWeight.w500,
                color: SkillHubColors.textSecondary,
              ),
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
            ),
          ],
        ),
      ),
    );
  }
}
