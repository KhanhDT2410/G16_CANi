import 'dart:convert';

class WorkerNotification {
  final String notificationId;
  final String title;
  final String body;
  final String type;
  final bool isRead;
  final String? referenceType;
  final String? referenceId;
  final String? data;
  final DateTime? createdAt;

  const WorkerNotification({
    required this.notificationId,
    required this.title,
    required this.body,
    required this.type,
    required this.isRead,
    this.referenceType,
    this.referenceId,
    this.data,
    this.createdAt,
  });

  factory WorkerNotification.fromJson(Map<String, dynamic> json) {
    final createdAtRaw = json['createdAt']?.toString();
    return WorkerNotification(
      notificationId: json['notificationId']?.toString() ?? '',
      title: json['title']?.toString().trim().isNotEmpty == true
          ? json['title'].toString().trim()
          : 'Thông báo mới',
      body: json['body']?.toString() ?? '',
      type: (json['type']?.toString() ?? 'SYSTEM').toUpperCase(),
      isRead: json['isRead'] == true,
      referenceType: json['referenceType']?.toString(),
      referenceId: json['referenceId']?.toString(),
      data: json['data'] is String
          ? json['data'] as String
          : (json['data'] != null ? jsonEncode(json['data']) : null),
      createdAt: createdAtRaw != null ? DateTime.tryParse(createdAtRaw)?.toLocal() : null,
    );
  }

  WorkerNotification copyWith({bool? isRead}) {
    return WorkerNotification(
      notificationId: notificationId,
      title: title,
      body: body,
      type: type,
      isRead: isRead ?? this.isRead,
      referenceType: referenceType,
      referenceId: referenceId,
      data: data,
      createdAt: createdAt,
    );
  }

  Map<String, dynamic> get parsedDataMap {
    if (data == null || data!.trim().isEmpty) return const {};
    try {
      final decoded = jsonDecode(data!);
      if (decoded is Map) {
        return Map<String, dynamic>.from(decoded);
      }
    } catch (_) {
      // ignore malformed payload string
    }
    return const {};
  }

  Map<String, dynamic> toEventMap() {
    final extra = parsedDataMap;
    return {
      'notificationId': notificationId,
      'type': type,
      'referenceType': referenceType,
      'referenceId': referenceId,
      if (extra.isNotEmpty) 'payload': extra,
    };
  }

  bool get isEmergency {
    final upperTitle = title.toUpperCase();
    final upperType = type.toUpperCase();
    final payloadType = parsedDataMap['type']?.toString().toUpperCase() ?? '';
    return upperType.contains('EMERGENCY') ||
        payloadType.contains('EMERGENCY') ||
        upperTitle.contains('KHẨN CẤP') ||
        upperTitle.contains('[GẤP]');
  }

  String formatTimeVi({DateTime? now}) {
    final dt = createdAt;
    if (dt == null) return '';
    final refNow = now ?? DateTime.now();
    final diff = refNow.difference(dt);

    if (diff.inSeconds < 60 && !diff.isNegative) {
      return 'Vừa xong';
    }
    if (diff.inMinutes < 60 && !diff.isNegative) {
      return '${diff.inMinutes} phút trước';
    }
    if (diff.inHours < 24 && dt.day == refNow.day && dt.month == refNow.month && dt.year == refNow.year) {
      return '${diff.inHours} giờ trước';
    }

    final hh = dt.hour.toString().padLeft(2, '0');
    final mm = dt.minute.toString().padLeft(2, '0');
    final yesterday = refNow.subtract(const Duration(days: 1));
    if (dt.year == yesterday.year && dt.month == yesterday.month && dt.day == yesterday.day) {
      return 'Hôm qua $hh:$mm';
    }

    final dd = dt.day.toString().padLeft(2, '0');
    final mo = dt.month.toString().padLeft(2, '0');
    return '$dd/$mo/${dt.year} $hh:$mm';
  }
}
