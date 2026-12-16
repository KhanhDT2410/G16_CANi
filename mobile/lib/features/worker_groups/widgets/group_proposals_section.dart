import 'package:flutter/material.dart';

import 'package:cani/features/worker_groups/models/group_proposal_models.dart';

class GroupProposalsSection extends StatelessWidget {
  final List<GroupProposalModel> proposals;
  final bool isLoading;
  final VoidCallback onRefresh;
  final ValueChanged<GroupProposalModel> onOpenMemberSheet;
  final ValueChanged<GroupProposalModel> onReject;

  const GroupProposalsSection({
    super.key,
    required this.proposals,
    required this.isLoading,
    required this.onRefresh,
    required this.onOpenMemberSheet,
    required this.onReject,
  });

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Expanded(
              child: Text(
                'Lời mời ca cho đội (${proposals.length})',
                style: theme.textTheme.titleMedium?.copyWith(
                  fontWeight: FontWeight.bold,
                  color: colorScheme.onSurface,
                ),
                overflow: TextOverflow.ellipsis,
              ),
            ),
            IconButton(
              icon: Icon(Icons.refresh_rounded, color: colorScheme.primary, size: 20),
              tooltip: 'Tải lại lời mời ca',
              onPressed: onRefresh,
            ),
          ],
        ),
        const SizedBox(height: 8),
        if (isLoading)
          Center(
            child: Padding(
              padding: const EdgeInsets.all(20),
              child: CircularProgressIndicator(color: colorScheme.primary),
            ),
          )
        else if (proposals.isEmpty)
          Container(
            width: double.infinity,
            padding: const EdgeInsets.all(16),
            decoration: BoxDecoration(
              color: colorScheme.surface,
              borderRadius: BorderRadius.circular(12),
              border: Border.all(color: colorScheme.outlineVariant),
            ),
            child: Column(
              children: [
                Icon(Icons.event_busy_rounded, size: 32, color: colorScheme.onSurfaceVariant),
                const SizedBox(height: 6),
                Text(
                  'Chưa có lời mời ca nào cho đội',
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
              ],
            ),
          )
        else
          ...proposals.map((p) => _GroupProposalCard(
                proposal: p,
                onOpenMemberSheet: () => onOpenMemberSheet(p),
                onReject: () => onReject(p),
              )),
      ],
    );
  }
}

class _GroupProposalCard extends StatelessWidget {
  final GroupProposalModel proposal;
  final VoidCallback onOpenMemberSheet;
  final VoidCallback onReject;

  const _GroupProposalCard({
    required this.proposal,
    required this.onOpenMemberSheet,
    required this.onReject,
  });

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final p = proposal;
    final isPending = p.status.toUpperCase() == 'PENDING';
    final minSize = p.minPackSize;
    final maxSlots = p.effectiveMaxSlots;

    return Container(
      margin: const EdgeInsets.only(bottom: 10),
      padding: const EdgeInsets.all(14),
      decoration: BoxDecoration(
        color: colorScheme.surface,
        borderRadius: BorderRadius.circular(16),
        border: Border.all(color: colorScheme.outlineVariant),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              if (p.emergency) ...[
                Container(
                  padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
                  decoration: BoxDecoration(
                    color: colorScheme.errorContainer,
                    borderRadius: BorderRadius.circular(6),
                  ),
                  child: Text(
                    'GẤP',
                    style: TextStyle(
                      fontSize: 11,
                      fontWeight: FontWeight.bold,
                      color: colorScheme.onErrorContainer,
                    ),
                  ),
                ),
                const SizedBox(width: 6),
              ],
              Expanded(
                child: Text(
                  p.eventName?.isNotEmpty == true
                      ? p.eventName!
                      : (p.jobType ?? 'Lời mời ca'),
                  style: theme.textTheme.titleSmall?.copyWith(
                    fontWeight: FontWeight.bold,
                    color: colorScheme.onSurface,
                  ),
                  overflow: TextOverflow.ellipsis,
                ),
              ),
            ],
          ),
          if (p.jobType != null &&
              p.eventName?.isNotEmpty == true &&
              p.jobType != p.eventName)
            Padding(
              padding: const EdgeInsets.only(top: 2),
              child: Text(
                p.jobType!,
                style: theme.textTheme.bodySmall?.copyWith(
                  color: colorScheme.onSurfaceVariant,
                ),
              ),
            ),
          const SizedBox(height: 10),
          Wrap(
            spacing: 8,
            runSpacing: 6,
            children: [
              _PillBadge(
                label: 'Còn ${p.remainingWorkers ?? 0} chỗ',
                colorScheme: colorScheme,
              ),
              _PillBadge(
                label: '${p.eligibleCount ?? 0} thành viên đủ điều kiện',
                colorScheme: colorScheme,
              ),
            ],
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              Icon(Icons.schedule_rounded, size: 14, color: colorScheme.onSurfaceVariant),
              const SizedBox(width: 4),
              Expanded(
                child: Text(
                  '${formatHm(p.startTime)} - ${formatHm(p.endTime)}'
                  '${p.startTime != null ? ' (${p.startTime!.day}/${p.startTime!.month})' : ''}',
                  style: theme.textTheme.bodySmall?.copyWith(
                    fontWeight: FontWeight.w600,
                    color: colorScheme.onSurfaceVariant,
                  ),
                  overflow: TextOverflow.ellipsis,
                ),
              ),
            ],
          ),
          const SizedBox(height: 4),
          Row(
            children: [
              Icon(Icons.attach_money_rounded, size: 14, color: colorScheme.onSurfaceVariant),
              const SizedBox(width: 4),
              Text(
                p.hourlyWage != null
                    ? '${formatWage(p.hourlyWage)} đ/giờ'
                    : 'Thỏa thuận lương',
                style: theme.textTheme.bodySmall?.copyWith(
                  fontWeight: FontWeight.w600,
                  color: colorScheme.onSurfaceVariant,
                ),
              ),
            ],
          ),
          if (p.expiresAt != null) ...[
            const SizedBox(height: 4),
            Row(
              children: [
                Icon(Icons.hourglass_bottom_rounded, size: 14, color: colorScheme.onSurfaceVariant),
                const SizedBox(width: 4),
                Text(
                  p.status.toUpperCase() == 'EXPIRED'
                      ? 'Đã hết hạn'
                      : 'Hết hạn: ${formatHm(p.expiresAt)}',
                  style: theme.textTheme.bodySmall?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
              ],
            ),
          ],
          const SizedBox(height: 10),
          Container(
            padding: const EdgeInsets.all(10),
            decoration: BoxDecoration(
              color: colorScheme.primaryContainer.withValues(alpha: 0.35),
              borderRadius: BorderRadius.circular(8),
              border: Border.all(color: colorScheme.primaryContainer),
            ),
            child: Row(
              children: [
                Icon(Icons.info_outline_rounded, size: 16, color: colorScheme.primary),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    maxSlots >= minSize
                        ? 'Chọn linh hoạt từ $minSize đến $maxSlots thành viên đủ điều kiện để cùng nhận ca.'
                        : 'Cần tối thiểu $minSize thành viên đủ điều kiện để nhận ca theo đội.',
                    style: theme.textTheme.bodySmall?.copyWith(
                      fontWeight: FontWeight.w500,
                      color: colorScheme.onSurface,
                    ),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 4),
          Align(
            alignment: Alignment.centerRight,
            child: TextButton.icon(
              onPressed: onOpenMemberSheet,
              icon: const Icon(Icons.visibility_outlined, size: 14),
              label: const Text('Xem trạng thái đội', style: TextStyle(fontSize: 12)),
              style: TextButton.styleFrom(visualDensity: VisualDensity.compact),
            ),
          ),
          if (isPending) ...[
            const SizedBox(height: 8),
            Row(
              children: [
                Expanded(
                  child: OutlinedButton.icon(
                    onPressed: onReject,
                    icon: const Icon(Icons.close_rounded, size: 15),
                    label: const Text('Từ chối', style: TextStyle(fontSize: 12.5)),
                    style: OutlinedButton.styleFrom(
                      foregroundColor: colorScheme.error,
                      side: BorderSide(color: colorScheme.error),
                      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                    ),
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: FilledButton.icon(
                    onPressed: onOpenMemberSheet,
                    icon: const Icon(Icons.check_rounded, size: 16),
                    label: const Text(
                      'Chọn đội hình',
                      style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.bold),
                    ),
                    style: FilledButton.styleFrom(
                      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
                      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(10)),
                    ),
                  ),
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

class _PillBadge extends StatelessWidget {
  final String label;
  final ColorScheme colorScheme;

  const _PillBadge({required this.label, required this.colorScheme});

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 4),
      decoration: BoxDecoration(
        color: colorScheme.primaryContainer.withValues(alpha: 0.4),
        border: Border.all(color: colorScheme.primaryContainer),
        borderRadius: BorderRadius.circular(99),
      ),
      child: Text(
        label,
        style: TextStyle(
          fontSize: 11.5,
          fontWeight: FontWeight.w600,
          color: colorScheme.primary,
        ),
      ),
    );
  }
}
