import 'package:flutter/material.dart';

import 'package:cani/features/worker_groups/models/group_proposal_models.dart';

class GroupShiftsSection extends StatelessWidget {
  final List<GroupShiftModel> shifts;
  final bool isLoading;
  final bool isCurrentUserLeader;
  final ValueChanged<GroupShiftModel> onOpenSubstitute;

  const GroupShiftsSection({
    super.key,
    required this.shifts,
    required this.isLoading,
    required this.isCurrentUserLeader,
    required this.onOpenSubstitute,
  });

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Icon(Icons.event_note_rounded, size: 18, color: colorScheme.primary),
            const SizedBox(width: 6),
            Text(
              'Ca làm của đội (${shifts.length})',
              style: theme.textTheme.titleMedium?.copyWith(
                fontWeight: FontWeight.bold,
                color: colorScheme.onSurface,
              ),
            ),
          ],
        ),
        const SizedBox(height: 10),
        if (isLoading)
          Center(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: CircularProgressIndicator(color: colorScheme.primary),
            ),
          )
        else if (shifts.isEmpty)
          Container(
            width: double.infinity,
            padding: const EdgeInsets.all(14),
            decoration: BoxDecoration(
              color: colorScheme.surface,
              borderRadius: BorderRadius.circular(12),
              border: Border.all(color: colorScheme.outlineVariant),
            ),
            child: Text(
              'Đội chưa có ca làm việc nào được phân công.',
              style: theme.textTheme.bodySmall?.copyWith(
                color: colorScheme.onSurfaceVariant,
              ),
            ),
          )
        else
          ...shifts.map((gs) => Container(
                margin: const EdgeInsets.only(bottom: 10),
                padding: const EdgeInsets.all(12),
                decoration: BoxDecoration(
                  color: colorScheme.surface,
                  borderRadius: BorderRadius.circular(12),
                  border: Border.all(color: colorScheme.outlineVariant),
                ),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      '${gs.eventName} — ${gs.jobType}',
                      style: theme.textTheme.titleSmall?.copyWith(
                        fontWeight: FontWeight.bold,
                        color: colorScheme.onSurface,
                      ),
                    ),
                    const SizedBox(height: 6),
                    Text(
                      'Xác nhận: ${gs.confirmedCount} · Đã check-in: ${gs.checkedInCount} · Hoàn thành: ${gs.completedCount} · Hủy: ${gs.cancelledCount}',
                      style: theme.textTheme.bodySmall?.copyWith(
                        color: colorScheme.onSurfaceVariant,
                      ),
                    ),
                    if (isCurrentUserLeader && gs.hasVacancyFromCancellation) ...[
                      const SizedBox(height: 8),
                      Align(
                        alignment: Alignment.centerRight,
                        child: OutlinedButton.icon(
                          onPressed: () => onOpenSubstitute(gs),
                          icon: const Icon(Icons.swap_horiz_rounded, size: 16),
                          label: const Text('Cử người thế chỗ'),
                        ),
                      ),
                    ],
                  ],
                ),
              )),
      ],
    );
  }
}
