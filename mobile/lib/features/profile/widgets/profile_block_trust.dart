// CANi · tab "Tài khoản" — Block 2 · Trust & Skill Strip.
// avg rating, tier, total SP, tiến độ tới tier kế — widget dumb, screen truyền values.

import 'package:flutter/material.dart';

import 'package:cani/features/profile/widgets/profile_tokens.dart';
import 'package:cani/features/skill_verification/widgets/skill_hub_theme.dart';

class ProfileTrustSkillStrip extends StatelessWidget {
  const ProfileTrustSkillStrip({
    required this.totalSp,
    required this.tier,
    required this.avgRating,
    required this.nextThreshold,
    required this.nextTierLabel,
    this.onTap,
    super.key,
  });

  final int totalSp;
  final String tier; // code: 'GOLD', 'SILVER', ...
  final double avgRating; // 0..5, 0 = chưa có rating
  final int nextThreshold;
  final String nextTierLabel;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final t = Theme.of(context).profileX;
    final tierColor = SkillHubColors.getTierColor(tier);
    final progress = (totalSp / nextThreshold).clamp(0.0, 1.0);
    return Container(
      margin: const EdgeInsets.symmetric(horizontal: 16, vertical: 8),
      decoration: BoxDecoration(
        color: t.surface,
        borderRadius: BorderRadius.circular(t.radius),
        border: Border.all(color: t.border),
      ),
      child: Material(
        color: Colors.transparent,
        borderRadius: BorderRadius.circular(t.radius),
        child: InkWell(
          borderRadius: BorderRadius.circular(t.radius),
          onTap: onTap,
          child: Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              children: [
                Row(
                  children: [
                    Flexible(
                      child: Text(
                        'TÍN NHIỆM & KỸ NĂNG',
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: Theme.of(context).textTheme.labelLarge?.copyWith(
                              color: t.muted,
                              fontWeight: FontWeight.w600,
                              letterSpacing: 0.5,
                            ),
                      ),
                    ),
                    const SizedBox(width: 8),
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 3),
                      decoration: BoxDecoration(
                        color: t.surface,
                        borderRadius: BorderRadius.circular(99),
                        border: Border.all(color: tierColor),
                      ),
                      child: Text(
                        SkillHubColors.getDevelopmentAndTierLabel(tier),
                        style: Theme.of(context)
                            .textTheme
                            .labelSmall
                            ?.copyWith(color: tierColor, fontWeight: FontWeight.w600),
                      ),
                    ),
                    if (onTap != null) ...[
                      const SizedBox(width: 6),
                      Icon(
                        Icons.chevron_right_rounded,
                        size: 18,
                        color: t.muted,
                      ),
                    ],
                  ],
                ),
                const SizedBox(height: 12),
                Row(
                  crossAxisAlignment: CrossAxisAlignment.center,
                  children: [
                    Column(
                      children: [
                        Text(
                          avgRating > 0 ? avgRating.toStringAsFixed(1) : '—',
                          style: Theme.of(context)
                              .textTheme
                              .headlineMedium
                              ?.copyWith(color: t.accentDeep, fontWeight: FontWeight.bold),
                        ),
                        Text(
                          avgRating > 0 ? 'Đánh giá TB' : 'Chưa có đánh giá',
                          style: Theme.of(context).textTheme.bodySmall?.copyWith(color: t.muted),
                        ),
                      ],
                    ),
                    const SizedBox(width: 18),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            mainAxisAlignment: MainAxisAlignment.spaceBetween,
                            children: [
                              Flexible(
                                child: Text(
                                  '$totalSp điểm kỹ năng',
                                  maxLines: 1,
                                  overflow: TextOverflow.ellipsis,
                                  style: Theme.of(context)
                                      .textTheme
                                      .titleMedium
                                      ?.copyWith(color: t.text, fontWeight: FontWeight.w600),
                                ),
                              ),
                              if (onTap != null) ...[
                                const SizedBox(width: 6),
                                Flexible(
                                  child: Text(
                                    'Trung tâm kỹ năng',
                                    maxLines: 1,
                                    overflow: TextOverflow.ellipsis,
                                    style: Theme.of(context).textTheme.bodySmall?.copyWith(
                                          color: t.accent,
                                          fontWeight: FontWeight.w600,
                                        ),
                                  ),
                                ),
                              ],
                            ],
                          ),
                          const SizedBox(height: 6),
                          LinearProgressIndicator(
                            minHeight: 8,
                            value: progress,
                            color: t.accent,
                            backgroundColor: t.skeleton,
                            borderRadius: BorderRadius.circular(4),
                          ),
                          const SizedBox(height: 4),
                          Text(
                            totalSp >= nextThreshold
                                ? 'Đã đạt mốc tối đa $nextTierLabel ($totalSp điểm kỹ năng)'
                                : 'Cần ${nextThreshold - totalSp} điểm kỹ năng để lên $nextTierLabel',
                            style: Theme.of(context).textTheme.bodySmall?.copyWith(color: t.muted),
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}
