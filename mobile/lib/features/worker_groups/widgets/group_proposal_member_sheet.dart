import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/features/worker_groups/models/group_proposal_models.dart';
import 'package:cani/features/worker_groups/providers/worker_group_provider.dart';
import 'package:cani/shared/widgets/cani_snackbar.dart';
import 'package:cani/shared/widgets/confirm_accept_shift_dialog.dart';

/// Bottom sheet Interactive (Flexible Roster Squad Picker):
/// - Thành viên xanh (không cảnh báo): tự động tick sẵn (tối đa maxClaimableSlots).
/// - Thành viên vàng (có Soft Warning): cho phép Leader cân nhắc & tick chọn.
/// - Thành viên đỏ (không đạt Hard Filter): vô hiệu hóa checkbox + hiện lý do cụ thể.
class GroupProposalMemberSheet extends ConsumerStatefulWidget {
  final String groupId;
  final GroupProposalModel proposal;
  final bool allowSelection;
  final Future<void> Function(List<String> selectedWorkerIds)? onConfirm;

  const GroupProposalMemberSheet({
    super.key,
    required this.groupId,
    required this.proposal,
    this.allowSelection = true,
    this.onConfirm,
  });

  @override
  ConsumerState<GroupProposalMemberSheet> createState() =>
      _GroupProposalMemberSheetState();
}

class _GroupProposalMemberSheetState
    extends ConsumerState<GroupProposalMemberSheet> {
  final Set<String> _selectedIds = {};
  bool _initializedSelection = false;
  bool _isSubmitting = false;

  @override
  void initState() {
    super.initState();
    if (widget.proposal.proposalId.isNotEmpty) {
      Future.microtask(() => ref
          .read(workerGroupsProvider.notifier)
          .loadEligibleMembers(widget.groupId, widget.proposal.proposalId));
    }
  }

  void _syncDefaultSelection(GroupProposalModel proposal) {
    if (_initializedSelection || proposal.eligibleMembers.isEmpty) return;
    _initializedSelection = true;
    final maxSlots = proposal.effectiveMaxSlots;
    final eligibleSorted = proposal.eligibleMembers.where((m) => m.eligible).toList()
      ..sort((a, b) {
        if (a.hasWarnings != b.hasWarnings) return a.hasWarnings ? 1 : -1;
        if (a.isLeader != b.isLeader) return a.isLeader ? -1 : 1;
        return (a.distanceKm ?? 999).compareTo(b.distanceKm ?? 999);
      });
    for (final m in eligibleSorted.take(maxSlots)) {
      _selectedIds.add(m.workerId);
    }
  }

  Future<void> _handleConfirm(GroupProposalModel proposal) async {
    if (_isSubmitting) return;
    final confirmed = await showConfirmAcceptShiftDialog(
      context,
      shiftLabel: '${proposal.jobType} (${_selectedIds.length} người)',
      eventName: proposal.eventName,
    );
    if (!confirmed || !mounted) return;
    setState(() => _isSubmitting = true);
    final chosen = _selectedIds.toList();
    if (widget.onConfirm != null) {
      await widget.onConfirm!(chosen);
      if (mounted) {
        setState(() => _isSubmitting = false);
        Navigator.of(context).pop(true);
      }
      return;
    }
    final result = await ref
        .read(workerGroupsProvider.notifier)
        .acceptGroupProposal(widget.groupId, proposal.proposalId, chosen);
    if (!mounted) return;
    setState(() => _isSubmitting = false);
    if (result.success) {
      final messenger = ScaffoldMessenger.maybeOf(context);
      Navigator.of(context).pop(true);
      CaniSnackBar.show(
        context,
        message: 'Đội của bạn đã nhận ca cho ${chosen.length} thành viên!',
        tone: CaniNoticeTone.success,
        icon: Icons.groups_rounded,
        messenger: messenger,
      );
    } else {
      CaniSnackBar.show(
        context,
        message: result.message ?? 'Không thể xác nhận nhận ca cho đội.',
        tone: CaniNoticeTone.error,
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    final state = ref.watch(workerGroupsProvider);
    final fresh = widget.proposal.proposalId.isNotEmpty
        ? state.groupProposals
            .where((p) => p.proposalId == widget.proposal.proposalId)
            .firstOrNull
        : null;
    final proposal = fresh ?? widget.proposal;
    _syncDefaultSelection(proposal);

    final members = proposal.eligibleMembers;
    final minSize = proposal.minPackSize;
    final maxSlots = proposal.effectiveMaxSlots;
    final eligibleCount = members.where((m) => m.eligible).length;
    final selectedCount = _selectedIds.length;
    final canSubmit = widget.allowSelection &&
        proposal.status == 'PENDING' &&
        selectedCount >= minSize &&
        selectedCount <= maxSlots &&
        !_isSubmitting;

    return Container(
      constraints: const BoxConstraints(maxHeight: 620),
      padding: const EdgeInsets.fromLTRB(16, 20, 16, 20),
      decoration: BoxDecoration(
        color: colorScheme.surface,
        borderRadius: const BorderRadius.vertical(top: Radius.circular(20)),
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Center(
            child: Container(
              width: 36,
              height: 4,
              decoration: BoxDecoration(
                color: colorScheme.outlineVariant,
                borderRadius: BorderRadius.circular(2),
              ),
            ),
          ),
          const SizedBox(height: 16),
          Row(
            children: [
              Icon(Icons.groups_rounded, color: colorScheme.primary, size: 22),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  'Chọn đội hình ($selectedCount/$maxSlots · Tối thiểu $minSize)',
                  style: theme.textTheme.titleMedium?.copyWith(
                    fontWeight: FontWeight.bold,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 6),
          Text(
            widget.proposal.eventName?.isNotEmpty == true
                ? '${widget.proposal.eventName} — ${widget.proposal.jobType ?? "Ca làm việc"}'
                : (widget.proposal.jobType ?? 'Ca làm việc'),
            style: theme.textTheme.bodyMedium?.copyWith(
              color: colorScheme.onSurfaceVariant,
            ),
          ),
          const SizedBox(height: 12),
          Container(
            padding: const EdgeInsets.all(10),
            decoration: BoxDecoration(
              color: colorScheme.primaryContainer.withAlpha(50),
              borderRadius: BorderRadius.circular(10),
              border: Border.all(color: colorScheme.primaryContainer),
            ),
            child: Row(
              children: [
                Icon(Icons.info_outline_rounded, size: 18, color: colorScheme.primary),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    'Có $eligibleCount thành viên đủ điều kiện. Chọn từ $minSize đến $maxSlots người để chốt ca đồng thời. Thành viên có cảnh báo vàng vẫn có thể chọn sau khi bạn xác nhận với họ.',
                    style: theme.textTheme.bodySmall?.copyWith(
                      color: colorScheme.onSurface,
                      fontWeight: FontWeight.w500,
                    ),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 12),
          if (members.isEmpty)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 24),
              child: Center(
                child: Text(
                  'Đang kiểm tra trạng thái thành viên...',
                  style: theme.textTheme.bodyMedium?.copyWith(
                    color: colorScheme.onSurfaceVariant,
                  ),
                ),
              ),
            )
          else
            Flexible(
              child: ListView.separated(
                shrinkWrap: true,
                itemCount: members.length,
                separatorBuilder: (context, index) => const Divider(height: 1),
                itemBuilder: (ctx, idx) {
                  final m = members[idx];
                  final isSelected = _selectedIds.contains(m.workerId);
                  final Color toneColor = !m.eligible
                      ? Colors.redAccent
                      : (m.hasWarnings ? const Color(0xFFD97706) : Colors.green);
                  final String badgeText = !m.eligible
                      ? 'Không đạt'
                      : (m.hasWarnings ? 'Cảnh báo' : 'Sẵn sàng');

                  return InkWell(
                    onTap: (!widget.allowSelection || !m.eligible)
                        ? null
                        : () {
                            setState(() {
                              if (isSelected) {
                                _selectedIds.remove(m.workerId);
                              } else if (_selectedIds.length < maxSlots) {
                                _selectedIds.add(m.workerId);
                              }
                            });
                          },
                    child: Padding(
                      padding: const EdgeInsets.symmetric(vertical: 10, horizontal: 4),
                      child: Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          if (widget.allowSelection)
                            Checkbox(
                              value: m.eligible && isSelected,
                              onChanged: !m.eligible
                                  ? null
                                  : (checked) {
                                      setState(() {
                                        if (checked == true &&
                                            _selectedIds.length < maxSlots) {
                                          _selectedIds.add(m.workerId);
                                        } else {
                                          _selectedIds.remove(m.workerId);
                                        }
                                      });
                                    },
                              activeColor: const Color(0xFF0D9488),
                            ),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Row(
                                  children: [
                                    Flexible(
                                      child: Text(
                                        m.fullName,
                                        style: theme.textTheme.bodyMedium?.copyWith(
                                          fontWeight: FontWeight.w600,
                                        ),
                                      ),
                                    ),
                                    if (m.isLeader) ...[
                                      const SizedBox(width: 6),
                                      Container(
                                        padding: const EdgeInsets.symmetric(
                                            horizontal: 6, vertical: 2),
                                        decoration: BoxDecoration(
                                          color: const Color(0xFF0D9488).withAlpha(24),
                                          borderRadius: BorderRadius.circular(4),
                                        ),
                                        child: const Text(
                                          'Trưởng nhóm',
                                          style: TextStyle(
                                            fontSize: 10,
                                            fontWeight: FontWeight.bold,
                                            color: Color(0xFF0F766E),
                                          ),
                                        ),
                                      ),
                                    ],
                                    if (m.distanceKm != null) ...[
                                      const SizedBox(width: 6),
                                      Text(
                                        '${m.distanceKm!.toStringAsFixed(1)} km',
                                        style: theme.textTheme.bodySmall?.copyWith(
                                          color: colorScheme.onSurfaceVariant,
                                        ),
                                      ),
                                    ],
                                  ],
                                ),
                                if (!m.eligible)
                                  Text(
                                    m.reasonMessage?.isNotEmpty == true
                                        ? m.reasonMessage!
                                        : groupEligibilityReasonLabel(m.reasonCode),
                                    style: theme.textTheme.bodySmall?.copyWith(
                                      color: Colors.redAccent,
                                    ),
                                  ),
                                if (m.eligible && m.hasWarnings)
                                  ...m.warningCodes.map(
                                    (wc) => Text(
                                      '⚠️ ${groupEligibilityReasonLabel(wc)}',
                                      style: theme.textTheme.bodySmall?.copyWith(
                                        color: const Color(0xFFB45309),
                                      ),
                                    ),
                                  ),
                              ],
                            ),
                          ),
                          const SizedBox(width: 8),
                          Container(
                            padding: const EdgeInsets.symmetric(
                                horizontal: 8, vertical: 3),
                            decoration: BoxDecoration(
                              color: toneColor.withAlpha(24),
                              borderRadius: BorderRadius.circular(6),
                            ),
                            child: Text(
                              badgeText,
                              style: TextStyle(
                                fontSize: 11,
                                fontWeight: FontWeight.bold,
                                color: toneColor,
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                  );
                },
              ),
            ),
          const SizedBox(height: 16),
          Row(
            children: [
              Expanded(
                child: OutlinedButton(
                  style: OutlinedButton.styleFrom(
                    minimumSize: const Size.fromHeight(44),
                    shape: RoundedRectangleBorder(
                      borderRadius: BorderRadius.circular(10),
                    ),
                  ),
                  onPressed: () => Navigator.of(context).pop(),
                  child: const Text('Đóng'),
                ),
              ),
              if (widget.allowSelection && proposal.status == 'PENDING') ...[
                const SizedBox(width: 10),
                Expanded(
                  flex: 2,
                  child: FilledButton(
                    style: FilledButton.styleFrom(
                      backgroundColor: const Color(0xFF0D9488),
                      minimumSize: const Size.fromHeight(44),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(10),
                      ),
                    ),
                    onPressed: canSubmit ? () => _handleConfirm(proposal) : null,
                    child: _isSubmitting
                        ? const SizedBox(
                            height: 18,
                            width: 18,
                            child: CircularProgressIndicator(
                                strokeWidth: 2, color: Colors.white),
                          )
                        : Text('Nhận ca ($selectedCount người)'),
                  ),
                ),
              ],
            ],
          ),
        ],
      ),
    );
  }
}
