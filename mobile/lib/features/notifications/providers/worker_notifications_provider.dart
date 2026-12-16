import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/utils/app_error_formatter.dart';
import 'package:cani/features/notifications/data/notification_repository.dart';
import 'package:cani/features/notifications/models/worker_notification.dart';

enum NotificationFilterMode { all, unread }

class WorkerNotificationsState {
  final List<WorkerNotification> items;
  final int unreadCount;
  final bool isLoading;
  final bool isMarkingAll;
  final NotificationFilterMode filter;
  final String? errorMessage;

  const WorkerNotificationsState({
    this.items = const [],
    this.unreadCount = 0,
    this.isLoading = false,
    this.isMarkingAll = false,
    this.filter = NotificationFilterMode.all,
    this.errorMessage,
  });

  List<WorkerNotification> get filteredItems {
    if (filter == NotificationFilterMode.unread) {
      return items.where((n) => !n.isRead).toList();
    }
    return items;
  }

  WorkerNotificationsState copyWith({
    List<WorkerNotification>? items,
    int? unreadCount,
    bool? isLoading,
    bool? isMarkingAll,
    NotificationFilterMode? filter,
    String? errorMessage,
    bool clearError = false,
  }) {
    return WorkerNotificationsState(
      items: items ?? this.items,
      unreadCount: unreadCount ?? this.unreadCount,
      isLoading: isLoading ?? this.isLoading,
      isMarkingAll: isMarkingAll ?? this.isMarkingAll,
      filter: filter ?? this.filter,
      errorMessage: clearError ? null : (errorMessage ?? this.errorMessage),
    );
  }
}

final workerNotificationsProvider =
    StateNotifierProvider<WorkerNotificationsNotifier, WorkerNotificationsState>((ref) {
  return WorkerNotificationsNotifier(ref.watch(notificationRepositoryProvider));
});

class WorkerNotificationsNotifier extends StateNotifier<WorkerNotificationsState> {
  WorkerNotificationsNotifier(this._repo) : super(const WorkerNotificationsState());

  final NotificationRepository _repo;

  void setFilter(NotificationFilterMode mode) {
    if (state.filter == mode) return;
    state = state.copyWith(filter: mode);
  }

  void reset() {
    state = const WorkerNotificationsState();
  }

  Future<void> refreshUnreadCount() async {
    try {
      final count = await _repo.fetchUnreadCount();
      if (!mounted) return;
      state = state.copyWith(unreadCount: count < 0 ? 0 : count);
    } catch (_) {
      // ignore silent badge polling failures
    }
  }

  Future<void> loadNotifications({bool silent = false}) async {
    if (!silent) {
      state = state.copyWith(isLoading: true, clearError: true);
    }
    try {
      final results = await Future.wait<Object>([
        _repo.fetchNotifications(limit: 50),
        _repo.fetchUnreadCount(),
      ]);
      if (!mounted) return;
      final list = results[0] as List<WorkerNotification>;
      final count = results[1] as int;
      state = state.copyWith(
        items: list,
        unreadCount: count < 0 ? 0 : count,
        isLoading: false,
        clearError: true,
      );
    } catch (e) {
      if (!mounted) return;
      state = state.copyWith(
        isLoading: false,
        errorMessage: AppErrorFormatter.format(
          e,
          fallback: 'Không thể tải danh sách thông báo. Vui lòng thử lại.',
        ),
      );
    }
  }

  Future<void> markAsRead(String notificationId) async {
    final idx = state.items.indexWhere((n) => n.notificationId == notificationId);
    final wasUnread = idx != -1 && !state.items[idx].isRead;
    if (idx != -1 && wasUnread) {
      final updated = [...state.items];
      updated[idx] = updated[idx].copyWith(isRead: true);
      state = state.copyWith(
        items: updated,
        unreadCount: state.unreadCount > 0 ? state.unreadCount - 1 : 0,
      );
    }

    try {
      await _repo.markAsRead(notificationId);
      await refreshUnreadCount();
    } catch (_) {
      if (wasUnread) {
        await loadNotifications(silent: true);
      }
    }
  }

  Future<bool> markAllAsRead() async {
    if (state.isMarkingAll || state.unreadCount == 0) return false;
    final previousItems = state.items;
    final previousUnread = state.unreadCount;

    state = state.copyWith(
      isMarkingAll: true,
      items: state.items.map((n) => n.isRead ? n : n.copyWith(isRead: true)).toList(),
      unreadCount: 0,
    );

    try {
      await _repo.markAllAsRead();
      if (!mounted) return true;
      state = state.copyWith(isMarkingAll: false);
      return true;
    } catch (_) {
      if (!mounted) return false;
      state = state.copyWith(
        isMarkingAll: false,
        items: previousItems,
        unreadCount: previousUnread,
      );
      return false;
    }
  }
}
