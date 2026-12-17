import 'package:flutter/material.dart';

/// Hiển thị hộp thoại xác nhận trước khi Nhân sự thực hiện nhận ca làm việc.
Future<bool> showConfirmAcceptShiftDialog(
  BuildContext context, {
  String? shiftLabel,
  String? eventName,
}) async {
  final detailParts = <String>[
    if (shiftLabel != null && shiftLabel.trim().isNotEmpty) shiftLabel.trim(),
    if (eventName != null && eventName.trim().isNotEmpty) eventName.trim(),
  ];

  final confirmed = await showDialog<bool>(
    context: context,
    builder: (dialogContext) => AlertDialog(
      title: const Text('Xác nhận nhận ca'),
      content: Column(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text('Bạn có muốn nhận ca này không?'),
          if (detailParts.isNotEmpty) ...[
            const SizedBox(height: 8),
            Text(
              detailParts.join(' · '),
              style: TextStyle(
                fontSize: 13,
                fontWeight: FontWeight.w600,
                color: Theme.of(dialogContext).colorScheme.onSurfaceVariant,
              ),
            ),
          ],
        ],
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(dialogContext).pop(false),
          child: const Text('Không'),
        ),
        FilledButton(
          onPressed: () => Navigator.of(dialogContext).pop(true),
          child: const Text('Có'),
        ),
      ],
    ),
  );
  return confirmed == true;
}
