import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/app/cani_tokens.dart';
import 'package:cani/app/home_screen.dart';
import 'package:cani/core/notifications/notification_sync_router.dart';
import 'package:cani/features/notifications/models/worker_notification.dart';
import 'package:cani/features/notifications/providers/worker_notifications_provider.dart';
import 'package:cani/shared/widgets/cani_snackbar.dart';

class WorkerNotificationsScreen extends ConsumerStatefulWidget {
  const WorkerNotificationsScreen({super.key});

  @override
  ConsumerState<WorkerNotificationsScreen> createState() =>
      _WorkerNotificationsScreenState();
}

class _WorkerNotificationsScreenState extends ConsumerState<WorkerNotificationsScreen> {
  static const int _pageSize = 5;
  int _currentPage = 1;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (!mounted) return;
      ref.read(workerNotificationsProvider.notifier).loadNotifications();
    });
  }

  Future<void> _handleMarkAllAsRead() async {
    final ok = await ref.read(workerNotificationsProvider.notifier).markAllAsRead();
    if (!mounted) return;
    if (ok) {
      CaniSnackBar.show(
        context,
        message: 'Đã đánh dấu tất cả thông báo là đã đọc.',
        tone: CaniNoticeTone.success,
      );
    } else {
      CaniSnackBar.show(
        context,
        message: 'Không thể cập nhật trạng thái thông báo. Vui lòng thử lại.',
        tone: CaniNoticeTone.error,
      );
    }
  }

  void _handleSelectNotification(WorkerNotification item) {
    if (!item.isRead) {
      ref.read(workerNotificationsProvider.notifier).markAsRead(item.notificationId);
    }

    NotificationSyncRouter.syncFromRef(
      ref,
      [item.toEventMap()],
      isNotificationTap: true,
    );

    final type = item.type.toUpperCase();
    final refType = (item.referenceType ?? '').toUpperCase();
    final isProposal = type == 'PROPOSAL' ||
        type == 'NEW_PROPOSAL' ||
        type == 'EMERGENCY_PROPOSAL' ||
        refType == 'PROPOSAL';
    final isProfileSection = type.contains('EKYC') ||
        refType.contains('EKYC') ||
        type.contains('SKILL') ||
        refType.contains('SKILL') ||
        type.contains('SUPPORT') ||
        refType == 'SUPPORT_TICKET';

    final targetTab = isProposal ? 0 : (isProfileSection ? 2 : 1);
    ref.read(homeTabIndexProvider.notifier).state = targetTab;
    Navigator.of(context).popUntil((route) => route.isFirst);
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(workerNotificationsProvider);
    final cani = Theme.of(context).cani;
    final isDark = Theme.of(context).brightness == Brightness.dark;
    final filtered = state.filteredItems;
    final unreadInList = state.items.where((n) => !n.isRead).length;
    final effectiveUnreadCount = state.unreadCount > 0 ? state.unreadCount : unreadInList;

    return Scaffold(
      backgroundColor: cani.canvas,
      appBar: AppBar(
        backgroundColor: cani.surface,
        elevation: 0,
        scrolledUnderElevation: 0.5,
        surfaceTintColor: Colors.transparent,
        bottom: PreferredSize(
          preferredSize: const Size.fromHeight(1),
          child: Container(height: 1, color: cani.border),
        ),
        leading: IconButton(
          icon: Icon(Icons.arrow_back_ios_new_rounded, size: 19, color: cani.textMain),
          onPressed: () => Navigator.of(context).pop(),
        ),
        title: Text(
          'Thông báo',
          style: TextStyle(
            fontSize: 17,
            fontWeight: FontWeight.w800,
            color: cani.textMain,
          ),
        ),
        actions: [
          if (effectiveUnreadCount > 0)
            TextButton.icon(
              onPressed: state.isMarkingAll ? null : _handleMarkAllAsRead,
              icon: state.isMarkingAll
                  ? SizedBox(
                      width: 14,
                      height: 14,
                      child: CircularProgressIndicator(
                        strokeWidth: 2,
                        color: cani.brand,
                      ),
                    )
                  : Icon(Icons.done_all_rounded, size: 17, color: cani.brand),
              label: Text(
                'Đọc tất cả',
                style: TextStyle(
                  fontSize: 13,
                  fontWeight: FontWeight.w700,
                  color: cani.brand,
                ),
              ),
            ),
          const SizedBox(width: 6),
        ],
      ),
      body: Column(
        children: [
          Container(
            width: double.infinity,
            color: cani.surface,
            padding: const EdgeInsets.fromLTRB(16, 10, 16, 12),
            child: Row(
              children: [
                _FilterChipTab(
                  label: 'Tất cả (${state.items.length})',
                  selected: state.filter == NotificationFilterMode.all,
                  cani: cani,
                  onTap: () => ref
                      .read(workerNotificationsProvider.notifier)
                      .setFilter(NotificationFilterMode.all),
                ),
                const SizedBox(width: 8),
                _FilterChipTab(
                  label: 'Chưa đọc ($effectiveUnreadCount)',
                  selected: state.filter == NotificationFilterMode.unread,
                  cani: cani,
                  onTap: () => ref
                      .read(workerNotificationsProvider.notifier)
                      .setFilter(NotificationFilterMode.unread),
                ),
              ],
            ),
          ),
          Divider(height: 1, color: cani.border),
          Expanded(
            child: _buildBody(context, state, filtered, cani, isDark),
          ),
        ],
      ),
    );
  }

  Widget _buildBody(
    BuildContext context,
    WorkerNotificationsState state,
    List<WorkerNotification> filtered,
    CaniTokens cani,
    bool isDark,
  ) {
    if (state.isLoading && state.items.isEmpty) {
      return const Center(child: CircularProgressIndicator());
    }

    if (state.errorMessage != null && state.items.isEmpty) {
      return Center(
        child: Padding(
          padding: const EdgeInsets.all(24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(Icons.cloud_off_rounded, size: 48, color: cani.danger),
              const SizedBox(height: 12),
              Text(
                state.errorMessage!,
                textAlign: TextAlign.center,
                style: TextStyle(fontSize: 13.5, color: cani.textBody),
              ),
              const SizedBox(height: 16),
              FilledButton.icon(
                onPressed: () => ref.read(workerNotificationsProvider.notifier).loadNotifications(),
                icon: const Icon(Icons.refresh_rounded, size: 18),
                label: const Text('Thử lại'),
                style: FilledButton.styleFrom(backgroundColor: cani.brand),
              ),
            ],
          ),
        ),
      );
    }

    if (filtered.isEmpty) {
      final isUnreadFilter = state.filter == NotificationFilterMode.unread;
      return RefreshIndicator(
        onRefresh: () => ref.read(workerNotificationsProvider.notifier).loadNotifications(),
        child: ListView(
          physics: const AlwaysScrollableScrollPhysics(),
          children: [
            SizedBox(
              height: MediaQuery.of(context).size.height * 0.55,
              child: Center(
                child: Padding(
                  padding: const EdgeInsets.symmetric(horizontal: 28),
                  child: Column(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Container(
                        width: 64,
                        height: 64,
                        decoration: BoxDecoration(
                          shape: BoxShape.circle,
                          color: isDark ? cani.surface : cani.brandSoft,
                          border: Border.all(color: cani.border),
                        ),
                        child: Icon(
                          isUnreadFilter
                              ? Icons.mark_email_read_outlined
                              : Icons.notifications_none_rounded,
                          size: 30,
                          color: cani.brand,
                        ),
                      ),
                      const SizedBox(height: 14),
                      Text(
                        isUnreadFilter
                            ? 'Không có thông báo chưa đọc'
                            : 'Chưa có thông báo nào',
                        style: TextStyle(
                          fontSize: 15.5,
                          fontWeight: FontWeight.w800,
                          color: cani.textMain,
                        ),
                      ),
                      const SizedBox(height: 6),
                      Text(
                        isUnreadFilter
                            ? 'Bạn đã xem hết toàn bộ thông báo mới nhất.'
                            : 'Các đề xuất ca làm, thanh toán và cập nhật hồ sơ sẽ hiển thị tại đây.',
                        textAlign: TextAlign.center,
                        style: TextStyle(
                          fontSize: 13,
                          color: cani.textMuted,
                          height: 1.4,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ],
        ),
      );
    }

    final int totalPages = (filtered.length / _pageSize).ceil().clamp(1, 999999);
    final int safePage = _currentPage.clamp(1, totalPages);
    final int startIndex = (safePage - 1) * _pageSize;
    final List<WorkerNotification> pagedItems = filtered
        .skip(startIndex)
        .take(_pageSize)
        .toList();

    return RefreshIndicator(
      onRefresh: () => ref.read(workerNotificationsProvider.notifier).loadNotifications(),
      child: Column(
        children: [
          Expanded(
            child: ListView.separated(
              physics: const AlwaysScrollableScrollPhysics(),
              padding: const EdgeInsets.fromLTRB(14, 12, 14, 16),
              itemCount: pagedItems.length,
              separatorBuilder: (_, _) => const SizedBox(height: 10),
              itemBuilder: (context, index) {
                final item = pagedItems[index];
                return _NotificationCard(
                  item: item,
                  cani: cani,
                  isDark: isDark,
                  onTap: () => _handleSelectNotification(item),
                );
              },
            ),
          ),
          if (totalPages > 1)
            Container(
              padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 10),
              decoration: BoxDecoration(
                color: isDark ? cani.surface : Colors.white,
                border: Border(top: BorderSide(color: cani.border)),
              ),
              child: Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  OutlinedButton.icon(
                    onPressed: safePage > 1
                        ? () => setState(() => _currentPage = safePage - 1)
                        : null,
                    icon: const Icon(Icons.chevron_left_rounded, size: 18),
                    label: const Text('Trước'),
                  ),
                  Text(
                    'Trang $safePage / $totalPages',
                    style: TextStyle(
                      fontSize: 13,
                      fontWeight: FontWeight.w600,
                      color: cani.textMain,
                    ),
                  ),
                  OutlinedButton.icon(
                    onPressed: safePage < totalPages
                        ? () => setState(() => _currentPage = safePage + 1)
                        : null,
                    icon: const Icon(Icons.chevron_right_rounded, size: 18),
                    label: const Text('Sau'),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

class _FilterChipTab extends StatelessWidget {
  final String label;
  final bool selected;
  final CaniTokens cani;
  final VoidCallback onTap;

  const _FilterChipTab({
    required this.label,
    required this.selected,
    required this.cani,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(999),
      child: AnimatedContainer(
        duration: const Duration(milliseconds: 160),
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 7),
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(999),
          color: selected ? cani.brand : cani.canvas,
          border: Border.all(
            color: selected ? cani.brand : cani.border,
          ),
        ),
        child: Text(
          label,
          style: TextStyle(
            fontSize: 12.5,
            fontWeight: FontWeight.w700,
            color: selected ? Colors.white : cani.textBody,
          ),
        ),
      ),
    );
  }
}

class _NotificationCard extends StatelessWidget {
  final WorkerNotification item;
  final CaniTokens cani;
  final bool isDark;
  final VoidCallback onTap;

  const _NotificationCard({
    required this.item,
    required this.cani,
    required this.isDark,
    required this.onTap,
  });

  ({IconData icon, Color fg, Color bg}) _resolveVisuals() {
    final type = item.type.toUpperCase();
    final refType = (item.referenceType ?? '').toUpperCase();

    if (item.isEmergency) {
      return (icon: Icons.bolt_rounded, fg: cani.danger, bg: cani.dangerBg);
    }
    if (type.contains('PROPOSAL') || refType == 'PROPOSAL') {
      return (icon: Icons.work_outline_rounded, fg: cani.warning, bg: cani.warningBg);
    }
    if (type.contains('PAYMENT') || refType == 'PAYMENT') {
      return (icon: Icons.payments_outlined, fg: cani.success, bg: cani.successBg);
    }
    if (type.contains('EKYC') || refType.contains('EKYC')) {
      return (icon: Icons.verified_user_outlined, fg: cani.brand, bg: cani.brandSoft);
    }
    if (type.contains('SKILL') || refType.contains('SKILL')) {
      return (icon: Icons.workspace_premium_outlined, fg: cani.warning, bg: cani.warningBg);
    }
    if (type.contains('DISPUTE') || refType == 'DISPUTE') {
      return (icon: Icons.gavel_rounded, fg: cani.danger, bg: cani.dangerBg);
    }
    if (type.contains('SUPPORT') || refType == 'SUPPORT_TICKET') {
      return (icon: Icons.support_agent_rounded, fg: cani.brand, bg: cani.brandSoft);
    }
    if (type.contains('GROUP') || refType.contains('GROUP')) {
      return (icon: Icons.groups_outlined, fg: cani.accent, bg: cani.accentSoft);
    }
    return (icon: Icons.notifications_outlined, fg: cani.brand, bg: cani.brandSoft);
  }

  @override
  Widget build(BuildContext context) {
    final visuals = _resolveVisuals();
    final cardBg = !item.isRead
        ? (isDark ? cani.brandSoft.withValues(alpha: 0.25) : cani.brandSoft.withValues(alpha: 0.45))
        : cani.surface;
    final cardBorder = !item.isRead
        ? cani.brand.withValues(alpha: isDark ? 0.45 : 0.3)
        : cani.border;
    final timeStr = item.formatTimeVi();

    return Material(
      color: cardBg,
      borderRadius: BorderRadius.circular(14),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(14),
        child: Container(
          padding: const EdgeInsets.all(14),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(14),
            border: Border.all(color: cardBorder),
          ),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Container(
                width: 40,
                height: 40,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: visuals.bg,
                ),
                child: Icon(visuals.icon, size: 20, color: visuals.fg),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Expanded(
                          child: Text(
                            item.title,
                            style: TextStyle(
                              fontSize: 13.8,
                              fontWeight: item.isRead ? FontWeight.w600 : FontWeight.w800,
                              color: cani.textMain,
                              height: 1.3,
                            ),
                          ),
                        ),
                        if (!item.isRead) ...[
                          const SizedBox(width: 8),
                          Container(
                            width: 8,
                            height: 8,
                            margin: const EdgeInsets.only(top: 5),
                            decoration: BoxDecoration(
                              shape: BoxShape.circle,
                              color: cani.brand,
                            ),
                          ),
                        ],
                      ],
                    ),
                    if (item.body.trim().isNotEmpty) ...[
                      const SizedBox(height: 5),
                      Text(
                        item.body.trim(),
                        style: TextStyle(
                          fontSize: 12.8,
                          color: cani.textBody,
                          height: 1.4,
                        ),
                      ),
                    ],
                    if (timeStr.isNotEmpty) ...[
                      const SizedBox(height: 7),
                      Text(
                        timeStr,
                        style: TextStyle(
                          fontSize: 11.5,
                          fontWeight: FontWeight.w600,
                          color: cani.textMuted,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
