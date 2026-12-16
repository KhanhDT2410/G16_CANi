import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'package:cani/core/network/dio_client.dart';
import 'package:cani/features/notifications/models/worker_notification.dart';

final notificationRepositoryProvider = Provider<NotificationRepository>((ref) {
  return NotificationRepository(ref.watch(dioProvider));
});

class NotificationRepository {
  const NotificationRepository(this._dio);

  final Dio _dio;

  Future<List<WorkerNotification>> fetchNotifications({int limit = 50}) async {
    final res = await _dio.get(
      '/v1/notifications',
      queryParameters: {'limit': limit},
    );
    final raw = res.data is Map ? res.data['data'] : null;
    if (raw is! List) return const [];

    return raw
        .whereType<Map>()
        .map((e) => WorkerNotification.fromJson(Map<String, dynamic>.from(e)))
        .where((n) => n.notificationId.isNotEmpty)
        .toList();
  }

  Future<int> fetchUnreadCount() async {
    final res = await _dio.get('/v1/notifications/unread-count');
    final raw = res.data is Map ? res.data['data'] : null;
    if (raw is int) return raw;
    if (raw is num) return raw.toInt();
    return int.tryParse(raw?.toString() ?? '') ?? 0;
  }

  Future<void> markAsRead(String notificationId) async {
    await _dio.patch('/v1/notifications/$notificationId/read');
  }

  Future<void> markAllAsRead() async {
    await _dio.patch('/v1/notifications/read-all');
  }
}
