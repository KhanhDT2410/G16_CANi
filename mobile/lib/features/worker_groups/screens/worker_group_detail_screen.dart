import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/features/auth/auth.dart';
import 'package:cani/features/worker_groups/models/group_proposal_models.dart';
import 'package:cani/features/worker_groups/models/worker_group_models.dart';
import 'package:cani/features/worker_groups/providers/worker_group_provider.dart';
import 'package:cani/features/worker_groups/widgets/create_group_bottom_sheet.dart';
import 'package:cani/features/worker_groups/widgets/group_hero_card.dart';
import 'package:cani/features/worker_groups/widgets/group_members_section.dart';
import 'package:cani/features/worker_groups/widgets/group_proposal_member_sheet.dart';
import 'package:cani/features/worker_groups/widgets/group_proposals_section.dart';
import 'package:cani/features/worker_groups/widgets/group_shifts_section.dart';

class WorkerGroupDetailScreen extends ConsumerStatefulWidget {
  final WorkerGroupModel group;

  const WorkerGroupDetailScreen({super.key, required this.group});

  @override
  ConsumerState<WorkerGroupDetailScreen> createState() =>
      _WorkerGroupDetailScreenState();
}

class _WorkerGroupDetailScreenState
    extends ConsumerState<WorkerGroupDetailScreen> {
  @override
  void initState() {
    super.initState();
    Future.microtask(_loadAll);
  }

  Future<void> _loadAll() async {
    final notifier = ref.read(workerGroupsProvider.notifier);
    await Future.wait([
      notifier.loadMyGroups(),
      notifier.loadGroupMembers(widget.group.groupId),
      notifier.loadGroupProposals(widget.group.groupId),
      notifier.loadGroupShifts(widget.group.groupId),
    ]);
  }

  WorkerGroupModel _resolveGroup(WorkerGroupsState state) {
    return state.myGroups
            .where((g) => g.groupId == widget.group.groupId)
            .firstOrNull ??
        widget.group;
  }

  bool _isCurrentUserLeader(WorkerGroupsState state) {
    final authUser = ref.watch(authStateProvider).user;
    if (authUser == null) return false;
    final myMembership = state.currentGroupMembers
        .where((m) => m.userId == authUser.id && m.status.toUpperCase() == 'ACTIVE')
        .firstOrNull;
    return myMembership?.isLeader ?? false;
  }

  void _showSnack(String message, {required bool isError}) {
    if (!mounted) return;
    final colorScheme = Theme.of(context).colorScheme;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(message),
        backgroundColor: isError ? colorScheme.error : colorScheme.primary,
      ),
    );
  }

  void _openEditGroupSheet(WorkerGroupModel group) {
    showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (_) => CreateGroupBottomSheet(initialGroup: group),
    );
  }

  void _showDissolveDialog(WorkerGroupModel group) {
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    showDialog(
      context: context,
      builder: (ctx) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
        title: Row(
          children: [
            Icon(Icons.group_off_rounded, color: colorScheme.error),
            const SizedBox(width: 8),
            Expanded(
              child: Text(
                'Giải tán đội',
                style: theme.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold),
              ),
            ),
          ],
        ),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'Giải tán đội "${group.name}"? Mọi lời mời ca đang chờ sẽ bị hủy và đội sẽ ngừng hoạt động. Bạn có thể lập đội mới cùng tên sau khi giải tán.',
              style: theme.textTheme.bodyMedium,
            ),
            const SizedBox(height: 10),
            Text(
              'Các ca làm việc đã xác nhận trước đó và lịch sử ca đã hoàn thành của từng thành viên vẫn giữ nguyên hiệu lực.',
              style: theme.textTheme.bodySmall?.copyWith(color: colorScheme.onSurfaceVariant),
            ),
          ],
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(),
            child: const Text('Hủy'),
          ),
          FilledButton(
            style: FilledButton.styleFrom(
              backgroundColor: colorScheme.error,
              foregroundColor: colorScheme.onError,
              shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
            ),
            onPressed: () async {
              Navigator.of(ctx).pop();
              final result = await ref
                  .read(workerGroupsProvider.notifier)
                  .dissolveGroup(group.groupId);
              if (!mounted) return;
              if (result.success) {
                _showSnack('Đã giải tán đội thành công', isError: false);
                Navigator.of(context).pop();
              } else {
                _showSnack(
                  result.message ?? 'Giải tán đội thất bại. Vui lòng thử lại!',
                  isError: true,
                );
              }
            },
            child: const Text('Giải tán'),
          ),
        ],
      ),
    );
  }

  void _rejectProposal(GroupProposalModel proposal) {
    final reasonController = TextEditingController();
    final colorScheme = Theme.of(context).colorScheme;
    showDialog(
      context: context,
      builder: (ctx) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
        title: const Text('Từ chối lời mời ca'),
        content: TextField(
          controller: reasonController,
          decoration: InputDecoration(
            hintText: 'Lý do (tùy chọn)',
            border: OutlineInputBorder(borderRadius: BorderRadius.circular(10)),
            contentPadding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(),
            child: const Text('Hủy'),
          ),
          FilledButton(
            style: FilledButton.styleFrom(
              backgroundColor: colorScheme.error,
              foregroundColor: colorScheme.onError,
            ),
            onPressed: () async {
              final reason = reasonController.text.trim();
              Navigator.of(ctx).pop();
              final success = await ref
                  .read(workerGroupsProvider.notifier)
                  .rejectGroupProposal(widget.group.groupId, proposal.proposalId, reason);
              _showSnack(
                success ? 'Đã từ chối lời mời ca' : 'Từ chối thất bại. Vui lòng thử lại!',
                isError: !success,
              );
            },
            child: const Text('Từ chối'),
          ),
        ],
      ),
    );
  }

  void _openMemberSheet(GroupProposalModel p) {
    showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (_) => GroupProposalMemberSheet(
        groupId: widget.group.groupId,
        proposal: p,
      ),
    );
  }

  void _showTransferLeaderSheet() {
    final state = ref.read(workerGroupsProvider);
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;
    final candidates = state.currentGroupMembers
        .where((m) => m.status.toUpperCase() == 'ACTIVE' && !m.isLeader)
        .toList();

    showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (sheetCtx) => Container(
        padding: const EdgeInsets.all(16),
        decoration: BoxDecoration(
          color: colorScheme.surface,
          borderRadius: const BorderRadius.vertical(top: Radius.circular(16)),
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            Container(
              width: 36,
              height: 4,
              decoration: BoxDecoration(
                color: colorScheme.outlineVariant,
                borderRadius: BorderRadius.circular(2),
              ),
            ),
            const SizedBox(height: 14),
            Text(
              'Chuyển giao đội trưởng',
              style: theme.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold),
            ),
            const SizedBox(height: 4),
            Text(
              'Chọn thành viên tiếp quản (đề xuất ca đang chờ sẽ hết hạn)',
              style: theme.textTheme.bodySmall?.copyWith(color: colorScheme.onSurfaceVariant),
            ),
            const SizedBox(height: 12),
            if (candidates.isEmpty)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 12),
                child: Text(
                  'Không có thành viên đang hoạt động nào khác',
                  style: theme.textTheme.bodySmall?.copyWith(color: colorScheme.onSurfaceVariant),
                ),
              )
            else
              ...candidates.map(
                (m) => ListTile(
                  dense: true,
                  leading: CircleAvatar(
                    radius: 18,
                    backgroundColor: colorScheme.primaryContainer,
                    child: Text(
                      m.fullName.isNotEmpty ? m.fullName[0].toUpperCase() : 'W',
                      style: TextStyle(
                        fontWeight: FontWeight.bold,
                        color: colorScheme.onPrimaryContainer,
                      ),
                    ),
                  ),
                  title: Text(m.fullName, style: theme.textTheme.bodyMedium?.copyWith(fontWeight: FontWeight.w600)),
                  subtitle: Text(m.roleTitle ?? 'Thành viên'),
                  onTap: () async {
                    Navigator.of(sheetCtx).pop();
                    final result = await ref
                        .read(workerGroupsProvider.notifier)
                        .transferLeader(widget.group.groupId, m.workerId);
                    if (result.success) {
                      await _loadAll();
                    }
                    _showSnack(
                      result.success
                          ? 'Đã chuyển giao đội trưởng cho ${m.fullName}'
                          : (result.message ?? 'Chuyển giao thất bại. Vui lòng thử lại!'),
                      isError: !result.success,
                    );
                  },
                ),
              ),
          ],
        ),
      ),
    );
  }

  void _confirmRemoveMember(WorkerGroupMemberModel member, bool isSelf) {
    final isPending = member.status.toUpperCase() == 'PENDING';
    final colorScheme = Theme.of(context).colorScheme;
    final title = isSelf
        ? 'Rời nhóm'
        : (isPending ? 'Thu hồi lời mời' : 'Xóa thành viên');
    final content = isSelf
        ? 'Bạn có chắc chắn muốn rời khỏi nhóm này không?'
        : (isPending
            ? 'Bạn có chắc muốn thu hồi lời mời của "${member.fullName}"?'
            : 'Bạn có chắc muốn xóa "${member.fullName}" khỏi đội nhóm?');

    showDialog(
      context: context,
      builder: (ctx) => AlertDialog(
        shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(16)),
        title: Text(title),
        content: Text(content),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(ctx).pop(),
            child: const Text('Hủy'),
          ),
          FilledButton(
            style: FilledButton.styleFrom(
              backgroundColor: colorScheme.error,
              foregroundColor: colorScheme.onError,
            ),
            onPressed: () async {
              Navigator.of(ctx).pop();
              final result = await ref.read(workerGroupsProvider.notifier).removeMember(
                    groupId: widget.group.groupId,
                    workerId: member.workerId,
                  );
              if (!mounted) return;
              _showSnack(
                result.success
                    ? (isSelf ? 'Bạn đã rời khỏi nhóm' : 'Đã cập nhật trạng thái thành viên!')
                    : (result.message ?? 'Thao tác thất bại!'),
                isError: !result.success,
              );
              if (isSelf && result.success) {
                Navigator.of(context).pop();
              }
            },
            child: const Text('Xác nhận'),
          ),
        ],
      ),
    );
  }

  Future<void> _openSubstituteSheet(GroupShiftModel groupShift) async {
    final notifier = ref.read(workerGroupsProvider.notifier);
    final candidates = await notifier.loadSubstituteCandidates(
      widget.group.groupId,
      groupShift.shiftId,
    );
    if (!mounted) return;
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    showModalBottomSheet(
      context: context,
      isScrollControlled: true,
      backgroundColor: Colors.transparent,
      builder: (ctx) => Container(
        constraints: const BoxConstraints(maxHeight: 500),
        padding: const EdgeInsets.fromLTRB(16, 20, 16, 20),
        decoration: BoxDecoration(
          color: colorScheme.surface,
          borderRadius: const BorderRadius.vertical(top: Radius.circular(20)),
        ),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'Cử thành viên dự bị thế chỗ',
              style: theme.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold),
            ),
            const SizedBox(height: 4),
            Text(
              '${groupShift.eventName} — ${groupShift.jobType}',
              style: theme.textTheme.bodySmall?.copyWith(color: colorScheme.onSurfaceVariant),
            ),
            const SizedBox(height: 12),
            if (candidates.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 20),
                child: Center(
                  child: Text('Không có thành viên dự bị nào chưa tham gia ca này.'),
                ),
              )
            else
              Flexible(
                child: ListView.separated(
                  shrinkWrap: true,
                  itemCount: candidates.length,
                  separatorBuilder: (_, _) => const Divider(height: 1),
                  itemBuilder: (_, idx) {
                    final c = candidates[idx];
                    return ListTile(
                      contentPadding: EdgeInsets.zero,
                      title: Text(c.fullName, style: const TextStyle(fontWeight: FontWeight.w600)),
                      subtitle: Text(
                        !c.eligible
                            ? (c.reasonMessage ?? groupEligibilityReasonLabel(c.reasonCode))
                            : (c.hasWarnings
                                ? '⚠️ ${groupEligibilityReasonLabel(c.warningCodes.first)}'
                                : 'Sẵn sàng thế chỗ'),
                        style: TextStyle(
                          fontSize: 12,
                          color: !c.eligible
                              ? colorScheme.error
                              : (c.hasWarnings ? const Color(0xFFB45309) : Colors.green),
                        ),
                      ),
                      trailing: FilledButton(
                        onPressed: !c.eligible
                            ? null
                            : () async {
                                Navigator.of(ctx).pop();
                                final res = await notifier.substituteMember(
                                  widget.group.groupId,
                                  groupShift.shiftId,
                                  c.workerId,
                                );
                                _showSnack(
                                  res.success
                                      ? 'Đã cử ${c.fullName} thế chỗ thành công!'
                                      : (res.message ?? 'Không thể cử thế chỗ.'),
                                  isError: !res.success,
                                );
                              },
                        child: const Text('Cử đi'),
                      ),
                    );
                  },
                ),
              ),
          ],
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(workerGroupsProvider);
    final authUser = ref.watch(authStateProvider).user;
    final group = _resolveGroup(state);
    final isLeader = _isCurrentUserLeader(state);
    final activeMemberCount = state.currentGroupMembers
        .where((m) => m.status.toUpperCase() == 'ACTIVE')
        .length;
    final theme = Theme.of(context);
    final colorScheme = theme.colorScheme;

    return Scaffold(
      backgroundColor: colorScheme.surfaceContainerLowest,
      appBar: AppBar(
        title: Text(
          group.name,
          style: theme.textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold),
        ),
        backgroundColor: colorScheme.surface,
        foregroundColor: colorScheme.onSurface,
        elevation: 0.5,
        actions: [
          if (isLeader && group.isActive) ...[
            IconButton(
              icon: Icon(Icons.edit_rounded, color: colorScheme.primary),
              tooltip: 'Chỉnh sửa thông tin đội',
              onPressed: () => _openEditGroupSheet(group),
            ),
            IconButton(
              icon: Icon(Icons.group_off_rounded, color: colorScheme.error),
              tooltip: 'Giải tán đội',
              onPressed: () => _showDissolveDialog(group),
            ),
          ],
        ],
      ),
      body: RefreshIndicator(
        onRefresh: _loadAll,
        child: SingleChildScrollView(
          physics: const AlwaysScrollableScrollPhysics(),
          padding: const EdgeInsets.all(16),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              GroupHeroCard(
                group: group,
                activeMemberCount:
                    state.isMemberLoading ? group.memberCount : activeMemberCount,
              ),
              const SizedBox(height: 20),
              if (isLeader && group.isActive) ...[
                OutlinedButton.icon(
                  onPressed: _showTransferLeaderSheet,
                  icon: const Icon(Icons.account_balance_rounded, size: 15),
                  label: const Text(
                    'Chuyển giao đội trưởng',
                    style: TextStyle(fontSize: 12.5, fontWeight: FontWeight.w600),
                  ),
                  style: OutlinedButton.styleFrom(
                    foregroundColor: colorScheme.primary,
                    side: BorderSide(color: colorScheme.primaryContainer),
                    backgroundColor: colorScheme.primaryContainer.withValues(alpha: 0.35),
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                    shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(8)),
                  ),
                ),
                const SizedBox(height: 12),
                GroupProposalsSection(
                  proposals: state.groupProposals,
                  isLoading: state.isProposalLoading,
                  onRefresh: () => ref
                      .read(workerGroupsProvider.notifier)
                      .loadGroupProposals(group.groupId),
                  onOpenMemberSheet: _openMemberSheet,
                  onReject: _rejectProposal,
                ),
                const SizedBox(height: 16),
              ],
              GroupMembersSection(
                members: state.currentGroupMembers,
                isLoading: state.isMemberLoading,
                errorMessage: state.memberErrorMessage,
                onRetry: () => ref
                    .read(workerGroupsProvider.notifier)
                    .loadGroupMembers(group.groupId),
                isCurrentUserLeader: isLeader && group.isActive,
                currentUserId: authUser?.id,
                onRemoveOrLeave: _confirmRemoveMember,
              ),
              const SizedBox(height: 20),
              GroupShiftsSection(
                shifts: state.groupShifts,
                isLoading: state.isShiftsLoading,
                isCurrentUserLeader: isLeader && group.isActive,
                onOpenSubstitute: _openSubstituteSheet,
              ),
            ],
          ),
        ),
      ),
    );
  }
}
