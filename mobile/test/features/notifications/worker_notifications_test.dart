import 'package:dio/dio.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

import 'package:cani/app/theme.dart';
import 'package:cani/features/notifications/notifications.dart';

class _FakeNotificationRepository extends NotificationRepository {
  _FakeNotificationRepository(this._items) : super(Dio());

  final List<WorkerNotification> _items;
  final List<String> markedIds = [];
  bool markedAll = false;

  @override
  Future<List<WorkerNotification>> fetchNotifications({int limit = 50}) async {
    return List<WorkerNotification>.from(_items);
  }

  @override
  Future<int> fetchUnreadCount() async {
    return _items.where((n) => !n.isRead).length;
  }

  @override
  Future<void> markAsRead(String notificationId) async {
    markedIds.add(notificationId);
    final idx = _items.indexWhere((n) => n.notificationId == notificationId);
    if (idx != -1) {
      _items[idx] = _items[idx].copyWith(isRead: true);
    }
  }

  @override
  Future<void> markAllAsRead() async {
    markedAll = true;
    for (var i = 0; i < _items.length; i++) {
      _items[i] = _items[i].copyWith(isRead: true);
    }
  }
}

void main() {
  group('WorkerNotification model', () {
    test('parses JSON, emergency flag, and Vietnamese relative time', () {
      final now = DateTime(2026, 12, 17, 10, 30);
      final n = WorkerNotification.fromJson({
        'notificationId': 'n-1',
        'title': '[GẤP] Ca khẩn cấp lễ tân',
        'body': 'Cần bổ sung ngay tại Sảnh A',
        'type': 'PROPOSAL',
        'isRead': false,
        'referenceType': 'PROPOSAL',
        'referenceId': 'p-1',
        'createdAt': DateTime(2026, 12, 17, 10, 25).toUtc().toIso8601String(),
      });

      expect(n.isEmergency, isTrue);
      expect(n.isRead, isFalse);
      expect(n.formatTimeVi(now: now), '5 phút trước');
    });
  });

  group('WorkerNotificationBellButton & WorkerNotificationsScreen', () {
    testWidgets('shows unread badge, opens inbox, filters unread, and marks all read', (tester) async {
      final repo = _FakeNotificationRepository([
        WorkerNotification(
          notificationId: 'n-1',
          title: 'Đề xuất ca mới',
          body: 'Ca chạy sự kiện TechExpo',
          type: 'PROPOSAL',
          isRead: false,
          createdAt: DateTime.now().subtract(const Duration(minutes: 4)),
        ),
        WorkerNotification(
          notificationId: 'n-2',
          title: 'Đã duyệt eKYC',
          body: 'Hồ sơ định danh của bạn đã được duyệt.',
          type: 'EKYC',
          isRead: true,
          createdAt: DateTime.now().subtract(const Duration(hours: 2)),
        ),
      ]);

      final container = ProviderContainer(
        overrides: [
          notificationRepositoryProvider.overrideWithValue(repo),
        ],
      );
      addTearDown(container.dispose);

      await container.read(workerNotificationsProvider.notifier).refreshUnreadCount();

      await tester.pumpWidget(
        UncontrolledProviderScope(
          container: container,
          child: MaterialApp(
            theme: AppTheme.light,
            darkTheme: AppTheme.dark,
            themeMode: ThemeMode.dark,
            home: const Scaffold(
              body: SafeArea(
                child: Padding(
                  padding: EdgeInsets.all(16),
                  child: WorkerNotificationBellButton(),
                ),
              ),
            ),
          ),
        ),
      );
      await tester.pumpAndSettle();

      // Badge shows 1 unread notification
      expect(find.text('1'), findsOneWidget);

      // Tap bell -> navigates to WorkerNotificationsScreen
      await tester.tap(find.byType(WorkerNotificationBellButton));
      await tester.pumpAndSettle();

      expect(find.text('Thông báo'), findsOneWidget);
      expect(find.text('Đề xuất ca mới'), findsOneWidget);
      expect(find.text('Đã duyệt eKYC'), findsOneWidget);

      // Switch to Chưa đọc filter
      await tester.tap(find.text('Chưa đọc (1)'));
      await tester.pumpAndSettle();
      expect(find.text('Đề xuất ca mới'), findsOneWidget);
      expect(find.text('Đã duyệt eKYC'), findsNothing);

      // Mark all as read
      await tester.tap(find.text('Đọc tất cả'));
      await tester.pumpAndSettle();

      expect(repo.markedAll, isTrue);
      expect(container.read(workerNotificationsProvider).unreadCount, 0);
      expect(find.text('Không có thông báo chưa đọc'), findsOneWidget);
    });

    testWidgets('caps badge text at 99+ when unread count exceeds 99', (tester) async {
      final items = List.generate(
        105,
        (i) => WorkerNotification(
          notificationId: 'n-$i',
          title: 'TB $i',
          body: '',
          type: 'SYSTEM',
          isRead: false,
        ),
      );
      final repo = _FakeNotificationRepository(items);
      final container = ProviderContainer(
        overrides: [
          notificationRepositoryProvider.overrideWithValue(repo),
        ],
      );
      addTearDown(container.dispose);

      await container.read(workerNotificationsProvider.notifier).refreshUnreadCount();

      await tester.pumpWidget(
        UncontrolledProviderScope(
          container: container,
          child: const MaterialApp(
            home: Scaffold(
              body: Center(child: WorkerNotificationBellButton()),
            ),
          ),
        ),
      );
      await tester.pumpAndSettle();

      expect(find.text('99+'), findsOneWidget);
    });
  });
}
