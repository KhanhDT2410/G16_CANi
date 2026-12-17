import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/app/cani_tokens.dart';
import 'package:cani/features/notifications/providers/worker_notifications_provider.dart';
import 'package:cani/features/notifications/screens/worker_notifications_screen.dart';

/// Nút quả chuông thông báo kèm badge đỏ cho giao diện Worker (hỗ trợ cả Light/Dark mode).
class WorkerNotificationBellButton extends ConsumerWidget {
  const WorkerNotificationBellButton({
    super.key,
    this.onOpenScreen,
  });

  final VoidCallback? onOpenScreen;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final unreadCount = ref.watch(
      workerNotificationsProvider.select((s) => s.unreadCount),
    );
    final cani = Theme.of(context).cani;
    final isDark = Theme.of(context).brightness == Brightness.dark;
    final hasUnread = unreadCount > 0;
    final badgeText = unreadCount > 99 ? '99+' : '$unreadCount';

    return Semantics(
      button: true,
      label: hasUnread ? 'Thông báo ($unreadCount chưa đọc)' : 'Thông báo',
      child: Tooltip(
        message: 'Thông báo',
        child: Material(
          color: Colors.transparent,
          child: InkWell(
            onTap: () {
              if (hasUnread) {
                ref.read(workerNotificationsProvider.notifier).markAllAsRead();
              }
              if (onOpenScreen != null) {
                onOpenScreen!();
              } else {
                Navigator.of(context).push(
                  MaterialPageRoute(
                    builder: (_) => const WorkerNotificationsScreen(),
                  ),
                );
              }
            },
            borderRadius: BorderRadius.circular(999),
            child: ConstrainedBox(
              constraints: const BoxConstraints(minWidth: 42, minHeight: 42),
              child: Container(
                width: 42,
                height: 42,
                decoration: BoxDecoration(
                  shape: BoxShape.circle,
                  color: hasUnread
                      ? (isDark ? cani.brandSoft.withValues(alpha: 0.45) : cani.brandSoft)
                      : (isDark ? cani.surface : cani.canvas),
                  border: Border.all(
                    color: hasUnread
                        ? cani.brand.withValues(alpha: 0.45)
                        : cani.border,
                  ),
                ),
                child: Stack(
                  clipBehavior: Clip.none,
                  alignment: Alignment.center,
                  children: [
                    Icon(
                      hasUnread
                          ? Icons.notifications_active_outlined
                          : Icons.notifications_none_rounded,
                      size: 21,
                      color: hasUnread ? cani.brand : cani.textBody,
                    ),
                    if (hasUnread)
                      Positioned(
                        top: -3,
                        right: -3,
                        child: Container(
                          padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1.5),
                          constraints: const BoxConstraints(minWidth: 18, minHeight: 18),
                          decoration: BoxDecoration(
                            color: cani.danger,
                            borderRadius: BorderRadius.circular(999),
                            border: Border.all(
                              color: isDark ? cani.surface : Colors.white,
                              width: 1.5,
                            ),
                          ),
                          child: Center(
                            child: Text(
                              badgeText,
                              style: const TextStyle(
                                color: Colors.white,
                                fontSize: 9.5,
                                fontWeight: FontWeight.w800,
                                height: 1.1,
                              ),
                            ),
                          ),
                        ),
                      ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
