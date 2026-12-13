import 'package:cani/features/help_center/providers/help_center_providers.dart';
import 'package:cani/features/help_center/screens/help_center_screen.dart';
import 'package:cani/features/job_proposals/models/proposal_models.dart';
import 'package:cani/features/job_proposals/screens/attendance_qr_scanner_screen.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  testWidgets('Worker can open and read the attendance guide offline', (
    tester,
  ) async {
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          faqsListProvider.overrideWith(
            (ref) async => throw StateError('Offline'),
          ),
          myTicketsProvider.overrideWith(
            (ref) async => throw StateError('Offline'),
          ),
        ],
        child: const MaterialApp(home: HelpCenterScreen()),
      ),
    );
    await tester.pumpAndSettle();

    final guideEntry = find.widgetWithText(ListTile, 'Hướng dẫn sử dụng');
    expect(guideEntry, findsOneWidget);
    await tester.tap(guideEntry);
    await tester.pumpAndSettle();

    final attendanceGuide = find.widgetWithText(
      ListTile,
      'Điểm danh vào ca và kết ca bằng QR',
    );
    expect(attendanceGuide, findsOneWidget);
    await tester.tap(attendanceGuide);
    await tester.pumpAndSettle();

    expect(find.text('Các bước thực hiện'), findsOneWidget);
    expect(find.textContaining('Quét QR Vào ca'), findsOneWidget);

    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(attendanceGuide, findsOneWidget);

    await tester.pageBack();
    await tester.pumpAndSettle();
    expect(guideEntry, findsOneWidget);
  });

  testWidgets(
    'Attendance help works without a camera and returns to the scanner',
    (tester) async {
      final assignment = ShiftAssignmentItem(
        assignmentId: 'guide-assignment',
        shiftId: 'guide-shift',
        eventId: 'guide-event',
        eventName: 'Sự kiện thử nghiệm',
        venueAddress: 'Địa điểm thử nghiệm',
        jobType: 'Lễ tân',
        startTime: DateTime(2026, 12, 13, 8),
        endTime: DateTime(2026, 12, 13, 12),
        hourlyWage: 50000,
        totalPay: 200000,
        status: 'CONFIRMED',
        paymentStatus: 'NOT_DECLARED',
        declaredAmount: 0,
      );
      await tester.pumpWidget(
        ProviderScope(
          child: MaterialApp(
            home: AttendanceQrScannerScreen(
              assignment: assignment,
              isCheckin: true,
            ),
          ),
        ),
      );
      await tester.pumpAndSettle();

      final helpButton = find.byTooltip('Xem hướng dẫn điểm danh');
      await tester.tap(helpButton);
      await tester.pumpAndSettle();
      expect(find.text('Điểm danh vào ca và kết ca bằng QR'), findsOneWidget);

      await tester.pageBack();
      await tester.pumpAndSettle();
      expect(helpButton, findsOneWidget);
      expect(find.text('Quét QR Điểm Danh Vào Ca'), findsOneWidget);
    },
  );
}
