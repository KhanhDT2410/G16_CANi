import 'package:flutter/material.dart';

import 'package:cani/app/cani_tokens.dart';

/// Tiện ích định dạng ngày/giờ dùng chung cho các màn hình nhắn tin.
class ChatDateUtils {
  ChatDateUtils._();

  static bool isSameLocalDay(DateTime? a, DateTime? b) {
    if (a == null || b == null) return false;
    final la = a.toLocal();
    final lb = b.toLocal();
    return la.year == lb.year && la.month == lb.month && la.day == lb.day;
  }

  static String formatClockTime(DateTime dt) {
    final l = dt.toLocal();
    return '${l.hour.toString().padLeft(2, '0')}:${l.minute.toString().padLeft(2, '0')}';
  }

  static String formatDaySeparator(DateTime dt, {DateTime? now}) {
    final ref = (now ?? DateTime.now()).toLocal();
    final local = dt.toLocal();
    if (isSameLocalDay(local, ref)) return 'Hôm nay';
    final yesterday = DateTime(ref.year, ref.month, ref.day - 1);
    if (isSameLocalDay(local, yesterday)) return 'Hôm qua';
    final d = local.day.toString().padLeft(2, '0');
    final m = local.month.toString().padLeft(2, '0');
    return local.year == ref.year ? '$d/$m' : '$d/$m/${local.year}';
  }

  static String formatInboxTimestamp(DateTime? dt, {DateTime? now}) {
    if (dt == null) return '';
    final ref = (now ?? DateTime.now()).toLocal();
    final local = dt.toLocal();
    if (isSameLocalDay(local, ref)) return formatClockTime(local);
    final yesterday = DateTime(ref.year, ref.month, ref.day - 1);
    if (isSameLocalDay(local, yesterday)) return 'Hôm qua';
    final d = local.day.toString().padLeft(2, '0');
    final m = local.month.toString().padLeft(2, '0');
    return '$d/$m';
  }
}

/// Dải phân tách ngày gọn ở giữa danh sách tin nhắn.
class ChatDateSeparator extends StatelessWidget {
  const ChatDateSeparator({super.key, required this.date});

  final DateTime date;

  @override
  Widget build(BuildContext context) {
    final cani = Theme.of(context).cani;
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 10),
      child: Center(
        child: Container(
          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
          decoration: BoxDecoration(
            color: cani.surface,
            borderRadius: BorderRadius.circular(999),
            border: Border.all(color: cani.border),
          ),
          child: Text(
            ChatDateUtils.formatDaySeparator(date),
            style: TextStyle(
              fontSize: 11,
              fontWeight: FontWeight.w700,
              color: cani.textMuted,
            ),
          ),
        ),
      ),
    );
  }
}
